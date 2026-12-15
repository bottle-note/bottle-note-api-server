package app.bottlenote.vision.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.Admission;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.LabelCacheKey;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.ModelUsage;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.redis.testcontainers.RedisContainer;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Tag("integration")
@Testcontainers
@DisplayName("[integration] vision Redis 저장소")
class RedisVisionStoreIntegrationTest {

  @Container
  static final RedisContainer REDIS = new RedisContainer(DockerImageName.parse("redis:7.0.12"));

  private LettuceConnectionFactory connectionFactory;
  private StringRedisTemplate redisTemplate;

  @BeforeEach
  void setUp() {
    connectionFactory =
        new LettuceConnectionFactory(
            new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getFirstMappedPort()));
    connectionFactory.afterPropertiesSet();
    redisTemplate = new StringRedisTemplate(connectionFactory);
    redisTemplate.afterPropertiesSet();
    redisTemplate.getConnectionFactory().getConnection().serverCommands().flushDb();
  }

  @AfterEach
  void tearDown() {
    connectionFactory.destroy();
  }

  @Nested
  @DisplayName("분석 한도")
  class AdmissionCase {

    @Test
    @DisplayName("여러 Pod가 같은 Redis로 동시 실행 자리를 나눠 쓰고 돌려준 자리는 다시 쓸 수 있다")
    void 동시_실행_건수를_Pod_사이에서_센다() {
      RedisAnalysisAdmission podA = admission(2, Duration.ofMinutes(2), 100);
      RedisAnalysisAdmission podB = admission(2, Duration.ofMinutes(2), 100);

      Admission first = podA.admit(1L);
      Admission second = podB.admit(2L);
      Admission third = podA.admit(3L);
      podB.release((Admission.Granted) second);
      Admission fourth = podA.admit(3L);

      assertThat(first).isInstanceOf(Admission.Granted.class);
      assertThat(second).isInstanceOf(Admission.Granted.class);
      assertThat(third)
          .isEqualTo(new Admission.Rejected(VisionFailureReason.CONCURRENCY_LIMIT_EXCEEDED));
      assertThat(fourth).isInstanceOf(Admission.Granted.class);
    }

    @Test
    @DisplayName("돌려주지 못한 자리는 임대 시간이 지나면 풀린다")
    void 임대_시간이_지나면_자리가_풀린다() throws InterruptedException {
      RedisAnalysisAdmission store = admission(1, Duration.ofMillis(200), 100);
      store.admit(1L);

      Admission blocked = store.admit(2L);
      Thread.sleep(300);
      Admission afterLease = store.admit(2L);

      assertThat(blocked)
          .isEqualTo(new Admission.Rejected(VisionFailureReason.CONCURRENCY_LIMIT_EXCEEDED));
      assertThat(afterLease).isInstanceOf(Admission.Granted.class);
    }

    @Test
    @DisplayName("관리자별 건수가 한도에 닿으면 그 관리자만 거절하고 거절한 요청은 세지 않는다")
    void 관리자별_분석_건수를_센다() {
      RedisAnalysisAdmission store = admission(10, Duration.ofMinutes(2), 2);
      release(store, store.admit(1L));
      release(store, store.admit(1L));

      Admission overLimit = store.admit(1L);
      Admission otherAdmin = store.admit(2L);

      assertThat(overLimit)
          .isEqualTo(new Admission.Rejected(VisionFailureReason.CALL_LIMIT_EXCEEDED));
      assertThat(otherAdmin).isInstanceOf(Admission.Granted.class);
      assertThat(redisTemplate.opsForValue().get("bn:vision:{admission}:admin:1")).isEqualTo("2");
      assertThat(redisTemplate.getExpire("bn:vision:{admission}:admin:1")).isPositive();
    }

    @Test
    @DisplayName("동시 실행 한도로 거절한 요청은 관리자의 건수를 늘리지 않는다")
    void 동시_실행_거절은_건수에_넣지_않는다() {
      RedisAnalysisAdmission store = admission(1, Duration.ofMinutes(2), 100);
      store.admit(2L);

      store.admit(1L);

      assertThat(redisTemplate.opsForValue().get("bn:vision:{admission}:admin:1")).isNull();
    }

    private void release(RedisAnalysisAdmission store, Admission admission) {
      store.release((Admission.Granted) admission);
    }
  }

  @Nested
  @DisplayName("판독 캐시")
  class LabelCacheCase {
    private final LabelCacheKey key = new LabelCacheKey("f".repeat(64), "model-a", "prompt-1");
    private final LabelReading.Read reading =
        new LabelReading.Read(
            new BottleLabel(true, true, "GlenAllachie 8yo", "", "", "", "", ""),
            "model-a-2026",
            new ModelUsage(100, 20));

    @Test
    @DisplayName("판독 결과를 보관 기간과 함께 저장하고 같은 키로만 읽는다")
    void 판독_결과를_저장하고_읽을_수_있다() {
      RedisLabelReadingCache cache = cache(Duration.ofDays(7));

      cache.save(key, reading);

      assertThat(cache.find(key)).contains(reading);
      assertThat(cache.find(new LabelCacheKey(key.photoFingerprint(), "model-a", "prompt-2")))
          .isEmpty();
      assertThat(cache.find(new LabelCacheKey(key.photoFingerprint(), "model-b", "prompt-1")))
          .isEmpty();
      assertThat(redisTemplate.getExpire("bn:vision:label:" + "f".repeat(64) + ":model-a:prompt-1"))
          .isBetween(Duration.ofDays(7).toSeconds() - 5, Duration.ofDays(7).toSeconds());
    }

    @Test
    @DisplayName("읽을 수 없는 값은 없는 것으로 본다")
    void 깨진_값은_캐시가_없는_것으로_본다() {
      redisTemplate
          .opsForValue()
          .set("bn:vision:label:" + "f".repeat(64) + ":model-a:prompt-1", "not-json");

      assertThat(cache(Duration.ofDays(1)).find(key)).isEmpty();
    }
  }

  private RedisAnalysisAdmission admission(int maxConcurrent, Duration lease, int perAdmin) {
    return new RedisAnalysisAdmission(
        redisTemplate,
        properties(
            new VisionProperties.Limits(maxConcurrent, lease, perAdmin, Duration.ofDays(1)),
            Duration.ofDays(1)));
  }

  private RedisLabelReadingCache cache(Duration ttl) {
    return new RedisLabelReadingCache(
        redisTemplate,
        new ObjectMapper(),
        properties(
            new VisionProperties.Limits(2, Duration.ofMinutes(2), 100, Duration.ofDays(1)), ttl));
  }

  private static VisionProperties properties(VisionProperties.Limits limits, Duration cacheTtl) {
    return new VisionProperties(
        limits, new VisionProperties.LabelCache(cacheTtl), new VisionProperties.PhotoGate(null));
  }
}
