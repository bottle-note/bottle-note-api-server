package app.bottlenote.vision.repository;

import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.Admission;
import app.bottlenote.vision.domain.AnalysisAdmission;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

/**
 * 동시 실행 자리는 만료 시각을 점수로 둔 sorted set으로, 관리자별 건수는 기간 카운터로 센다. 두 확인과 증가를 스크립트 하나로 실행해 한도를 넘은 요청은 아무것도
 * 남기지 않는다.
 *
 * <p>자리를 잡은 동안 임대 시간의 1/3마다 만료 시각을 연장한다. 연장은 소유 토큰이 살아 있을 때만 하므로 Pod가 사라지면 임대 시간이 지나 자리가 풀린다. 연장
 * 작업만 JVM에 두고 자리 수는 Redis에만 둔다. 시각은 Pod마다 다를 수 있어 Redis 서버 시각을 쓴다.
 */
@Slf4j
@Repository
public class RedisAnalysisAdmission implements AnalysisAdmission, DisposableBean {
  // 두 key가 같은 slot에 있어야 Redis Cluster에서도 스크립트 하나로 실행할 수 있다
  private static final String SLOTS_KEY = "bn:vision:{admission}:slots";
  private static final String ADMIN_KEY_PREFIX = "bn:vision:{admission}:admin:";
  private static final long GRANTED = 0;
  private static final long CONCURRENCY_EXCEEDED = 1;
  private static final String NOW_MS =
      """
      local time = redis.call('TIME')
      local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
      """;
  // 공유 키의 만료는 가장 늦게 끝나는 토큰에 맞춘다. 임대 시간이 다른 Pod가 키를 먼저 만료시키지 않게 한다

  private static final DefaultRedisScript<Long> ADMIT =
      new DefaultRedisScript<>(
          NOW_MS
              + """
              redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now)
              if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2]) then return 1 end
              if tonumber(redis.call('GET', KEYS[2]) or '0') >= tonumber(ARGV[3]) then return 2 end
              if redis.call('INCR', KEYS[2]) == 1 then redis.call('PEXPIRE', KEYS[2], ARGV[4]) end
              redis.call('ZADD', KEYS[1], now + tonumber(ARGV[1]), ARGV[5])
              redis.call('PEXPIREAT', KEYS[1], redis.call('ZRANGE', KEYS[1], -1, -1, 'WITHSCORES')[2])
              return 0
              """,
          Long.class);

  private static final DefaultRedisScript<Long> RENEW =
      new DefaultRedisScript<>(
          NOW_MS
              + """
              local expiresAt = redis.call('ZSCORE', KEYS[1], ARGV[2])
              if not expiresAt or tonumber(expiresAt) <= now then return 0 end
              redis.call('ZADD', KEYS[1], 'XX', now + tonumber(ARGV[1]), ARGV[2])
              redis.call('PEXPIREAT', KEYS[1], redis.call('ZRANGE', KEYS[1], -1, -1, 'WITHSCORES')[2])
              return 1
              """,
          Long.class);

  private final StringRedisTemplate redisTemplate;
  private final VisionProperties.Limits limits;
  private final ScheduledExecutorService renewer =
      Executors.newSingleThreadScheduledExecutor(
          task -> {
            Thread thread = new Thread(task, "vision-admission-renewal");
            thread.setDaemon(true);
            return thread;
          });
  private final Map<String, ScheduledFuture<?>> renewals = new ConcurrentHashMap<>();

  public RedisAnalysisAdmission(StringRedisTemplate redisTemplate, VisionProperties properties) {
    this.redisTemplate = redisTemplate;
    this.limits = properties.limits();
  }

  @Override
  public Admission admit(Long adminId) {
    Objects.requireNonNull(adminId, "adminId는 필수입니다");
    String token = UUID.randomUUID().toString();
    Long code =
        redisTemplate.execute(
            ADMIT,
            List.of(SLOTS_KEY, ADMIN_KEY_PREFIX + adminId),
            millis(limits.analysisLease()),
            String.valueOf(limits.maxConcurrentAnalyses()),
            String.valueOf(limits.analysesPerAdmin()),
            millis(limits.adminWindow()),
            token);
    if (Objects.requireNonNull(code, "한도 스크립트가 결과를 돌려주지 않았습니다") == GRANTED) {
      scheduleRenewal(token);
      return new Admission.Granted(token);
    }
    return new Admission.Rejected(
        code == CONCURRENCY_EXCEEDED
            ? VisionFailureReason.CONCURRENCY_LIMIT_EXCEEDED
            : VisionFailureReason.CALL_LIMIT_EXCEEDED);
  }

  @Override
  public void release(Admission.Granted granted) {
    stopRenewal(granted.slotToken());
    redisTemplate.opsForZSet().remove(SLOTS_KEY, granted.slotToken());
  }

  /** 연장을 멈춘다. 잡고 있던 자리는 반납하지 않으므로 임대 시간이 지나야 풀린다. */
  @Override
  public void destroy() {
    renewer.shutdownNow();
    renewals.clear();
  }

  private void scheduleRenewal(String token) {
    long period = Math.max(1, limits.analysisLease().toMillis() / 3);
    renewals.put(
        token,
        renewer.scheduleAtFixedRate(() -> renew(token), period, period, TimeUnit.MILLISECONDS));
  }

  private void renew(String token) {
    try {
      Long renewed =
          redisTemplate.execute(RENEW, List.of(SLOTS_KEY), millis(limits.analysisLease()), token);
      if (!Long.valueOf(1).equals(renewed)) {
        stopRenewal(token);
      }
    } catch (DataAccessException e) {
      // 다음 주기에 다시 시도한다. 계속 실패하면 임대 시간이 지나 자리가 풀린다
      log.warn("[Vision] 동시 실행 자리를 연장하지 못했습니다 cause={}", e.getClass().getSimpleName());
    }
  }

  private void stopRenewal(String token) {
    Optional.ofNullable(renewals.remove(token)).ifPresent(renewal -> renewal.cancel(false));
  }

  private static String millis(Duration duration) {
    return String.valueOf(duration.toMillis());
  }
}
