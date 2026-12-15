package app.bottlenote.vision.repository;

import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.Admission;
import app.bottlenote.vision.domain.AnalysisAdmission;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

/**
 * 동시 실행 자리는 만료 시각을 점수로 둔 sorted set으로, 관리자별 건수는 기간 카운터로 센다. 두 확인과 증가를 스크립트 하나로 실행해 한도를 넘은 요청은 아무것도
 * 남기지 않는다.
 *
 * <p>Pod가 자리를 돌려주지 못하고 사라져도 임대 시간이 지나면 자리가 풀린다. 시각은 Pod마다 다를 수 있어 Redis 서버 시각을 쓴다.
 */
@Repository
public class RedisAnalysisAdmission implements AnalysisAdmission {
  // 두 key가 같은 slot에 있어야 Redis Cluster에서도 스크립트 하나로 실행할 수 있다
  private static final String SLOTS_KEY = "bn:vision:{admission}:slots";
  private static final String ADMIN_KEY_PREFIX = "bn:vision:{admission}:admin:";
  private static final long GRANTED = 0;
  private static final long CONCURRENCY_EXCEEDED = 1;

  private static final DefaultRedisScript<Long> ADMIT =
      new DefaultRedisScript<>(
          """
          local time = redis.call('TIME')
          local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
          redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now)
          if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2]) then return 1 end
          if tonumber(redis.call('GET', KEYS[2]) or '0') >= tonumber(ARGV[3]) then return 2 end
          if redis.call('INCR', KEYS[2]) == 1 then redis.call('EXPIRE', KEYS[2], ARGV[4]) end
          redis.call('ZADD', KEYS[1], now + tonumber(ARGV[1]), ARGV[5])
          redis.call('PEXPIRE', KEYS[1], ARGV[1])
          return 0
          """,
          Long.class);

  private final StringRedisTemplate redisTemplate;
  private final VisionProperties.Limits limits;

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
            String.valueOf(limits.analysisLease().toMillis()),
            String.valueOf(limits.maxConcurrentAnalyses()),
            String.valueOf(limits.analysesPerAdmin()),
            String.valueOf(limits.adminWindow().toSeconds()),
            token);
    if (Objects.requireNonNull(code, "한도 스크립트가 결과를 돌려주지 않았습니다") == GRANTED) {
      return new Admission.Granted(token);
    }
    return new Admission.Rejected(
        code == CONCURRENCY_EXCEEDED
            ? VisionFailureReason.CONCURRENCY_LIMIT_EXCEEDED
            : VisionFailureReason.CALL_LIMIT_EXCEEDED);
  }

  @Override
  public void release(Admission.Granted granted) {
    redisTemplate.opsForZSet().remove(SLOTS_KEY, granted.slotToken());
  }
}
