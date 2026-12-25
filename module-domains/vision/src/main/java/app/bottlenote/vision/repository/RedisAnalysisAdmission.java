package app.bottlenote.vision.repository;

import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.Admission;
import app.bottlenote.vision.domain.AnalysisAdmission;
import app.bottlenote.vision.domain.UserAnalysisAdmission;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
public class RedisAnalysisAdmission
    implements AnalysisAdmission, UserAnalysisAdmission, DisposableBean {
  // 두 key가 같은 slot에 있어야 Redis Cluster에서도 스크립트 하나로 실행할 수 있다
  private static final String HEALTH_KEY = "bn:vision:{admission}:health";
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
              + RedisAdmissionHealth.guard(6)
              + """
              redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now)
              if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2]) then return 1 end
              if tonumber(redis.call('GET', KEYS[2]) or '0') >= tonumber(ARGV[3]) then return 2 end
              if redis.call('INCR', KEYS[2]) == 1 then redis.call('PEXPIRE', KEYS[2], ARGV[4]) end
              local receipt = math.min(tonumber(ARGV[1]), redis.call('PTTL', KEYS[2]))
              if receipt > 0 then redis.call('SET', KEYS[4], '1', 'PX', receipt) end
              redis.call('ZADD', KEYS[1], now + tonumber(ARGV[1]), ARGV[5])
              redis.call('PEXPIREAT', KEYS[1], redis.call('ZRANGE', KEYS[1], -1, -1, 'WITHSCORES')[2])
              return 0
              """,
          Long.class);

  private static final String USER_KEY_PREFIX = "bn:vision:{admission}:user:";
  private static final ZoneId KST = ZoneId.of("Asia/Seoul");

  // 사용자별로 최대 10개만 검사한다. 종료되거나 만료된 슬롯의 미확정 예약은 사용량에서 뺀다.
  private static final String DAILY_USAGE =
      """
      local reset = (math.floor((now + 32400000) / 86400000) + 1) * 86400000 - 32400000
      redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now)
      local used, pending = 0, 0
      local entries = redis.call('HGETALL', KEYS[2])
      for i = 1, #entries, 2 do
        if entries[i+1] == 'used' then
          used = used + 1
        elseif redis.call('ZSCORE', KEYS[1], entries[i]) then
          pending = pending + 1
        else
          redis.call('HDEL', KEYS[2], entries[i])
        end
      end
      """;

  private static final DefaultRedisScript<List> QUOTA =
      new DefaultRedisScript<>(
          NOW_MS
              + RedisAdmissionHealth.quotaGuard()
              + DAILY_USAGE
              + "return {used, pending, reset}",
          List.class);

  private static final DefaultRedisScript<Long> RESERVE =
      new DefaultRedisScript<>(
          NOW_MS
              + RedisAdmissionHealth.guard(5)
              + DAILY_USAGE
              + """
          if used >= tonumber(ARGV[3]) then return -1 end
          if used + pending >= tonumber(ARGV[3]) then return -2 end
          if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2]) then return -3 end
          redis.call('HSET', KEYS[2], ARGV[4], 'pending')
          redis.call('PEXPIREAT', KEYS[2], reset)
          redis.call('ZADD', KEYS[1], now + tonumber(ARGV[1]), ARGV[4])
          redis.call('PEXPIREAT', KEYS[1], redis.call('ZRANGE', KEYS[1], -1, -1, 'WITHSCORES')[2])
          return reset
          """,
          Long.class);

  // 자정을 넘긴 요청은 전날의 예약으로 처리한다. 새 날짜의 같은 사용자 한도는 건드리지 않는다.
  private static final DefaultRedisScript<Long> CHARGE =
      new DefaultRedisScript<>(
          NOW_MS
              + RedisAdmissionHealth.guard(3)
              + """
          local expiry = redis.call('ZSCORE', KEYS[1], ARGV[1])
          if not expiry or tonumber(expiry) <= now then return 0 end
          if now >= tonumber(ARGV[2]) then return 1 end
          if redis.call('HEXISTS', KEYS[2], ARGV[1]) == 0 then return 0 end
          redis.call('HSET', KEYS[2], ARGV[1], 'used')
          return 1
          """,
          Long.class);

  private static final DefaultRedisScript<Long> ACTIVE =
      new DefaultRedisScript<>(
          NOW_MS
              + RedisAdmissionHealth.guard(3)
              + """
      local expiry = redis.call('ZSCORE', KEYS[1], ARGV[1])
      if not expiry or tonumber(expiry) <= now then return 0 end
      if now >= tonumber(ARGV[2]) or redis.call('HGET', KEYS[2], ARGV[1]) == 'used' then return 1 end
      return 0
      """,
          Long.class);

  // 응답이 유실된 요청의 토큰만 취소한다. 관리자의 다음 집계 기간에서는 이전 차감을 취소하지 않는다.
  private static final DefaultRedisScript<Long> CANCEL_ADMIN =
      new DefaultRedisScript<>(
          """
      redis.call('ZREM', KEYS[1], ARGV[1])
      if redis.call('DEL', KEYS[4]) == 1 and tonumber(redis.call('GET', KEYS[2]) or '0') > 0 then
        redis.call('DECR', KEYS[2])
      end
      return 1
      """,
          Long.class);

  private static final DefaultRedisScript<Long> CANCEL_USER =
      new DefaultRedisScript<>(
          """
      redis.call('ZREM', KEYS[1], ARGV[1])
      if redis.call('HGET', KEYS[2], ARGV[1]) == 'pending' then
        redis.call('HDEL', KEYS[2], ARGV[1])
      end
      return 1
      """,
          Long.class);

  private long acquire(
      DefaultRedisScript<Long> script, List<String> keys, String token, String... arguments) {
    try {
      Long result = redisTemplate.execute(script, keys, (Object[]) arguments);
      if (result == null)
        throw new org.springframework.dao.DataRetrievalFailureException("예약 결과 없음");
      return result;
    } catch (DataAccessException failure) {
      try {
        redisTemplate.execute(script == ADMIT ? CANCEL_ADMIN : CANCEL_USER, keys, token);
      } catch (DataAccessException cleanup) {
        log.warn("[Vision] 예약 반납 실패로 임대 만료까지 기다립니다 cause={}", cleanup.getClass().getSimpleName());
      }
      throw new VisionException(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
    }
  }

  private static List<String> userKeys(long userId) {
    return List.of(SLOTS_KEY, USER_KEY_PREFIX + userId, HEALTH_KEY);
  }

  @Override
  public Reservation reserve(long userId) {
    checkEnabled();
    String token = UUID.randomUUID().toString();
    long reset =
        acquire(
            RESERVE,
            userKeys(userId),
            token,
            millis(limits.analysisLease()),
            String.valueOf(limits.maxConcurrentAnalyses()),
            String.valueOf(DAILY_LIMIT),
            token,
            mode);
    RedisAdmissionHealth.check(reset);
    if (reset == -1) throw new VisionException(VisionExceptionCode.DAILY_ANALYSIS_LIMIT_EXCEEDED);
    if (reset == -2) throw new VisionException(VisionExceptionCode.ANALYSIS_PENDING);
    if (reset == -3)
      throw new VisionException(VisionExceptionCode.ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED);
    scheduleRenewal(token);
    return new Reservation(userId, token, reset);
  }

  @Override
  public void charge(Reservation reservation) {
    Long result =
        redisTemplate.execute(
            CHARGE,
            userKeys(reservation.userId()),
            reservation.token(),
            String.valueOf(reservation.resetAtMillis()),
            mode);
    if (result != null) RedisAdmissionHealth.check(result);
    if (!Long.valueOf(1).equals(result)) {
      throw new VisionException(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
    }
  }

  @Override
  public boolean active(Reservation reservation) {
    Long status =
        redisTemplate.execute(
            ACTIVE,
            userKeys(reservation.userId()),
            reservation.token(),
            String.valueOf(reservation.resetAtMillis()),
            mode);
    if (status != null && status <= -4) RedisAdmissionHealth.warn(status);
    return Long.valueOf(1).equals(status);
  }

  @Override
  public void refundUnsent(Reservation reservation) {
    redisTemplate.opsForHash().delete(USER_KEY_PREFIX + reservation.userId(), reservation.token());
  }

  @Override
  public void release(Reservation reservation) {
    release(new Admission.Granted(reservation.token()));
  }

  @Override
  public Quota quota(long userId) {
    List<?> result = redisTemplate.execute(QUOTA, userKeys(userId), mode);
    if (result != null && result.size() == 1 && result.getFirst() instanceof Number status) {
      RedisAdmissionHealth.warn(status.longValue());
    }
    if (result == null
        || result.size() != 3
        || result.stream().anyMatch(value -> !(value instanceof Number))) {
      throw new org.springframework.dao.DataRetrievalFailureException("분석 한도 응답 형식 오류");
    }
    int used = ((Number) result.get(0)).intValue();
    int pending = ((Number) result.get(1)).intValue();
    return new Quota(
        DAILY_LIMIT,
        used,
        pending,
        DAILY_LIMIT - used - pending,
        Instant.ofEpochMilli(((Number) result.get(2)).longValue()).atZone(KST).toOffsetDateTime());
  }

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

  private final boolean paused;
  private final String mode;

  @Autowired
  RedisAnalysisAdmission(
      VisionRedisClient client,
      VisionProperties properties,
      @Value("${bottlenote.vision.admission-paused:false}") boolean paused,
      @Value("${bottlenote.vision.strict-redis-startup:false}") boolean strictStartup) {
    this(client.template, properties, paused, strictStartup);
  }

  public RedisAnalysisAdmission(StringRedisTemplate redisTemplate, VisionProperties properties) {
    this(redisTemplate, properties, false, false);
  }

  RedisAnalysisAdmission(
      StringRedisTemplate redisTemplate,
      VisionProperties properties,
      boolean paused,
      boolean strictStartup) {
    this.paused = paused;
    this.mode = strictStartup ? "strict" : "local";
    this.redisTemplate = redisTemplate;
    this.limits = properties.limits();
  }

  private void checkEnabled() {
    if (paused) throw new VisionException(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
  }

  @Override
  public Admission admit(Long adminId) {
    checkEnabled();
    Objects.requireNonNull(adminId, "adminId는 필수입니다");
    String token = UUID.randomUUID().toString();
    long code =
        acquire(
            ADMIT,
            List.of(
                SLOTS_KEY,
                ADMIN_KEY_PREFIX + adminId,
                HEALTH_KEY,
                "bn:vision:{admission}:receipt:" + token),
            token,
            millis(limits.analysisLease()),
            String.valueOf(limits.maxConcurrentAnalyses()),
            String.valueOf(limits.analysesPerAdmin()),
            millis(limits.adminWindow()),
            token,
            mode);
    RedisAdmissionHealth.check(code);
    if (code == GRANTED) {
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
