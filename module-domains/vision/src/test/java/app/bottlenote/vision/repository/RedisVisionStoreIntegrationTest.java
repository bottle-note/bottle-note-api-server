package app.bottlenote.vision.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.Admission;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.LabelCacheKey;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.UserAnalysisAdmission.Reservation;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.redis.testcontainers.RedisContainer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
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

  private final List<RedisAnalysisAdmission> admissions = new ArrayList<>();

  @AfterEach
  void tearDown() {
    admissions.forEach(RedisAnalysisAdmission::destroy);
    connectionFactory.destroy();
  }

  @Test
  @DisplayName("예약은 처리됐지만 응답을 받지 못하면 그 요청의 자리와 횟수만 취소한다")
  void 예약_응답이_유실되어도_복구한다() {
    var ok = admission(2, Duration.ofMinutes(1), 100);
    var kept = ok.reserve(1);
    ok.charge(kept);
    var config =
        properties(
            new VisionProperties.Limits(2, Duration.ofMinutes(1), 100, Duration.ofDays(1)),
            Duration.ofDays(1));
    var lost = new RedisAnalysisAdmission(new LostReplyTemplate(connectionFactory), config);
    admissions.add(lost);
    assertThatThrownBy(() -> lost.reserve(1)).isInstanceOf(VisionException.class);
    assertThatThrownBy(() -> lost.admit(2L)).isInstanceOf(VisionException.class);
    assertThat(ok.quota(1).pending()).isZero();
    assertThat(ok.quota(1).used()).isOne();
    assertThat(redisTemplate.opsForValue().get("bn:vision:{admission}:admin:2")).isEqualTo("0");
    assertThat(redisTemplate.opsForZSet().range("bn:vision:{admission}:slots", 0, -1))
        .containsExactly(kept.token());
    ok.release(kept);
  }

  private static final class LostReplyTemplate extends StringRedisTemplate {
    LostReplyTemplate(LettuceConnectionFactory factory) {
      super(factory);
    }

    @Override
    public <T> T execute(RedisScript<T> script, List<String> keys, Object... args) {
      T response = super.execute(script, keys, args);
      if (script.getScriptAsString().contains("ZADD"))
        throw new QueryTimeoutException("예약 처리 후 응답 유실");
      return response;
    }
  }

  @Test
  @DisplayName("예약 이후 Redis 기준이 바뀌면 모든 Pod의 차감과 신규 분석을 막고 기존 예약은 반납한다")
  void 공유_한도_손실을_감지한다() {
    var first = admission(2, Duration.ofMinutes(1), 100);
    var second = admission(2, Duration.ofMinutes(1), 100);
    var reservation = first.reserve(1);
    String health = "bn:vision:{admission}:health";
    redisTemplate.opsForHash().put(health, "server", "previous");
    assertThatThrownBy(() -> first.charge(reservation))
        .isInstanceOfSatisfying(
            VisionException.class,
            e ->
                assertThat(e.getExceptionCode())
                    .isEqualTo(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE));
    first.refundUnsent(reservation);
    first.release(reservation);
    assertThatThrownBy(() -> second.reserve(1)).isInstanceOf(VisionException.class);
    assertThatThrownBy(() -> second.admit(2L)).isInstanceOf(VisionException.class);
    assertThat(redisTemplate.hasKey("bn:vision:{admission}:slots")).isFalse();
    redisTemplate.opsForHash().put(health, "until", "0");
    assertThat(second.quota(1).remaining()).isEqualTo(10);
  }

  @ParameterizedTest
  @ValueSource(strings = {"evicted", "oom"})
  @DisplayName("퇴거 수와 OOM 수가 바뀌면 사유를 구분해 차단하고 새 예약을 남기지 않는다")
  void 한도_위험_원인을_구분한다(String field) {
    var admission = admission(2, Duration.ofMinutes(1), 100);
    assertThat(admission.quota(1).remaining()).isEqualTo(10);
    String key = "bn:vision:{admission}:health";
    redisTemplate.opsForHash().put(key, field, "-1");
    assertThatThrownBy(() -> admission.reserve(1)).isInstanceOf(VisionException.class);
    assertThat(redisTemplate.opsForHash().get(key, "reason"))
        .isEqualTo(field.equals("oom") ? "-8" : "-7");
    assertThat(redisTemplate.hasKey("bn:vision:{admission}:slots")).isFalse();
    assertThat(redisTemplate.hasKey("bn:vision:{admission}:user:1")).isFalse();
  }

  @Test
  @DisplayName("기준값이 없고 오늘 Redis를 시작했다면 다음 한국 자정까지 엄격 모드에서 차단한다")
  void 재기동_직후_기준값을_확인한다() {
    String key = "bn:vision:{admission}:health";
    // 한국 정오부터 다음 자정까지의 경계는 실제 테스트 실행 시각과 분리한다.
    var check =
        new DefaultRedisScript<>(
            "local now = tonumber(ARGV[1])\n" + RedisAdmissionHealth.guard(2) + "return 1",
            Long.class);
    List<String> keys = List.of("unused1", "unused2", key);
    assertThat(redisTemplate.execute(check, keys, "10800000", "strict")).isEqualTo(-6L);
    assertThat(redisTemplate.execute(check, keys, "53999999", "strict")).isEqualTo(-6L);
    assertThat(redisTemplate.execute(check, keys, "54000000", "strict")).isEqualTo(1L);
  }

  @Test
  @DisplayName("비상 중지 설정은 Redis에 자리를 잡지 않고 신규 분석만 거절한다")
  void 비상_중지_시_예약하지_않는다() {
    var config =
        properties(
            new VisionProperties.Limits(2, Duration.ofMinutes(2), 100, Duration.ofDays(1)),
            Duration.ofDays(1));
    var paused = new RedisAnalysisAdmission(redisTemplate, config, true, false);
    admissions.add(paused);
    assertThatThrownBy(() -> paused.reserve(1)).isInstanceOf(VisionException.class);
    assertThatThrownBy(() -> paused.admit(2L)).isInstanceOf(VisionException.class);
    assertThat(redisTemplate.hasKey("bn:vision:{admission}:slots")).isFalse();
    assertThat(paused.quota(1).remaining()).isEqualTo(10);
  }

  @Test
  @DisplayName("9장 사용 후 서로 다른 Pod에서 동시에 요청해도 마지막 한 장만 예약한다")
  void 마지막_한_장만_예약한다() throws Exception {
    var a = admission(10, Duration.ofMinutes(1), 100);
    var b = admission(10, Duration.ofMinutes(1), 100);
    for (int i = 0; i < 9; i++) {
      Reservation token = a.reserve(1);
      b.charge(token);
      a.charge(token);
      a.release(token);
    }
    CyclicBarrier barrier = new CyclicBarrier(6);
    List<Future<Reservation>> results = new ArrayList<>();
    try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
      for (int i = 0; i < 6; i++) {
        var pod = i % 2 == 0 ? a : b;
        results.add(
            threads.submit(
                () -> {
                  barrier.await(5, TimeUnit.SECONDS);
                  try {
                    return pod.reserve(1);
                  } catch (VisionException e) {
                    assertThat(e.getExceptionCode())
                        .isEqualTo(VisionExceptionCode.ANALYSIS_PENDING);
                    return null;
                  }
                }));
      }
      List<Reservation> granted = new ArrayList<>();
      for (var future : results) {
        var token = future.get(10, TimeUnit.SECONDS);
        if (token != null) granted.add(token);
      }
      assertThat(granted).hasSize(1);
      assertThat(b.quota(1).pending()).isOne();
      assertThat(b.quota(1).remaining()).isZero();
      var token = granted.getFirst();
      a.release(token);
      var next = b.reserve(1);
      b.release(token);
      assertThat(a.quota(1).pending()).isOne();
      b.charge(next);
      b.release(next);
      assertThat(a.quota(1).used()).isEqualTo(10);
      assertThat(a.quota(2).remaining()).isEqualTo(10);
      org.assertj.core.api.Assertions.assertThatThrownBy(() -> a.reserve(1))
          .isInstanceOfSatisfying(
              VisionException.class,
              e ->
                  assertThat(e.getExceptionCode())
                      .isEqualTo(VisionExceptionCode.DAILY_ANALYSIS_LIMIT_EXCEEDED));
    }
  }

  @Test
  @DisplayName("Pod가 종료되면 미확정 예약만 풀리고 만료된 요청은 모델을 호출할 수 없다")
  void 만료된_예약은_확정할_수_없다() {
    var pod = admission(2, Duration.ofSeconds(1), 100);
    var other = admission(2, Duration.ofSeconds(1), 100);
    var pending = pod.reserve(1);
    var used = pod.reserve(1);
    pod.charge(used);
    pod.destroy();
    org.awaitility.Awaitility.await()
        .atMost(Duration.ofSeconds(5))
        .until(() -> other.quota(1).pending() == 0);
    assertThat(other.quota(1).remaining()).isEqualTo(9);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> other.charge(pending))
        .isInstanceOf(VisionException.class);
  }

  @Test
  @DisplayName("캐시 차감 취소를 반복해도 다른 Pod에서 차감한 사진은 유지한다")
  void 캐시_분석_한_건만_복구한다() {
    var first = admission(2, Duration.ofMinutes(1), 100);
    var second = admission(2, Duration.ofMinutes(1), 100);
    var model = first.reserve(1);
    var cached = second.reserve(1);
    first.charge(model);
    second.charge(cached);
    assertThat(first.quota(1).used()).isEqualTo(2);
    second.refundUnsent(cached);
    second.release(cached);
    first.refundUnsent(cached);
    first.release(model);
    assertThat(second.quota(1).used()).isOne();
    assertThat(second.quota(1).remaining()).isEqualTo(9);
  }

  @Test
  @DisplayName("자정을 넘긴 이전 예약은 오늘 예약을 차감하거나 반납하지 않는다")
  void 자정을_넘긴_예약을_분리한다() {
    var pod = admission(2, Duration.ofMinutes(1), 100);
    var old = pod.reserve(1);
    redisTemplate.delete("bn:vision:{admission}:user:1");
    var today = pod.reserve(1);
    pod.charge(new Reservation(1, old.token(), 0));
    pod.release(old);
    assertThat(pod.quota(1).used()).isZero();
    assertThat(pod.quota(1).pending()).isOne();
    assertThat(pod.quota(1).resetsAt().toLocalTime()).isEqualTo(java.time.LocalTime.MIDNIGHT);
    pod.release(today);
  }

  @Test
  @DisplayName("관리자가 자리를 쓰는 동안 서로 다른 사용자 요청이 경합하면 한 계정만 남은 자리를 예약한다")
  void 관리자와_서로_다른_사용자가_동시_실행_자리를_공유한다() throws Exception {
    var podA = admission(2, Duration.ofMinutes(1), 1);
    var podB = admission(2, Duration.ofMinutes(1), 1);
    var admin = (Admission.Granted) podA.admit(1L);

    List<Reservation> granted =
        concurrently(
            List.of(() -> reserveAvailableSlot(podA, 1), () -> reserveAvailableSlot(podB, 2)));

    assertThat(granted).hasSize(1);
    var winner = granted.getFirst();
    long otherUser = winner.userId() == 1 ? 2 : 1;
    assertThat(podB.quota(winner.userId()).pending()).isOne();
    assertThat(podB.quota(otherUser).remaining()).isEqualTo(10);
    assertThat(podB.admit(2L))
        .isEqualTo(new Admission.Rejected(VisionFailureReason.CONCURRENCY_LIMIT_EXCEEDED));

    podB.release(winner);
    podA.release(admin);
    var other = podB.reserve(otherUser);
    var otherAdmin = podA.admit(2L);
    assertThat(otherAdmin).isInstanceOf(Admission.Granted.class);
    podA.charge(other);
    podB.release(other);

    assertThat(podA.quota(winner.userId()).remaining()).isEqualTo(10);
    assertThat(podA.quota(otherUser).used()).isOne();
  }

  @Test
  @DisplayName("같은 예약을 두 Pod가 확정하는 중 반납하면 확정이 먼저 처리된 경우에만 한 장을 차감한다")
  void 동시_확정과_반납은_처리_순서대로_한도에_반영된다() throws Exception {
    var podA = admission(2, Duration.ofMinutes(1), 100);
    var podB = admission(2, Duration.ofMinutes(1), 100);
    var reservation = podA.reserve(1);
    var unsent = podB.reserve(1);

    List<Boolean> confirmations =
        concurrently(
            List.of(
                () -> chargeIfAvailable(podA, reservation),
                () -> chargeIfAvailable(podB, reservation),
                () -> {
                  podA.release(reservation);
                  podB.release(unsent);
                  return null;
                }));

    assertThat(confirmations).hasSize(2);
    var quota = podB.quota(1);
    int used = confirmations.contains(true) ? 1 : 0;
    assertThat(quota.used()).isEqualTo(used);
    assertThat(quota.pending()).isZero();
    assertThat(quota.remaining()).isEqualTo(10 - used);
    assertThatThrownBy(() -> podB.charge(unsent))
        .isInstanceOfSatisfying(
            VisionException.class,
            e ->
                assertThat(e.getExceptionCode())
                    .isEqualTo(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE));

    var retry = podB.reserve(1);
    podA.release(reservation);
    podA.release(unsent);
    podB.charge(retry);
    podB.release(retry);
    assertThat(podA.quota(1).used()).isEqualTo(used + 1);
  }

  @Test
  @DisplayName("짧은 사용자 임대가 만료되면 긴 관리자 임대를 유지하면서 미확정 예약만 복구한다")
  void 공유_키가_살아_있어도_만료된_예약은_복구한다() {
    var shortLease = admission(2, Duration.ofSeconds(1), 100);
    var longLease = admission(2, Duration.ofSeconds(30), 100);
    var admin = longLease.admit(1L);
    var pending = shortLease.reserve(1);
    assertThat(admin).isInstanceOf(Admission.Granted.class);
    assertThat(longLease.quota(1).pending()).isOne();

    shortLease.destroy();

    await().atMost(Duration.ofSeconds(5)).until(() -> longLease.quota(1).pending() == 0);
    assertThat(longLease.quota(1).remaining()).isEqualTo(10);
    assertThat(chargeIfAvailable(longLease, pending)).isFalse();
    var retry = longLease.reserve(2);
    assertThat(longLease.admit(3L))
        .isEqualTo(new Admission.Rejected(VisionFailureReason.CONCURRENCY_LIMIT_EXCEEDED));
    longLease.release(retry);
  }

  @Test
  @DisplayName("같은 날짜에 다시 예약하고 확정해도 사용량 키는 한국 시간 다음 자정에 만료된다")
  void 확정과_재예약이_사용량_키의_만료_시각을_늘리지_않는다() {
    var pod = admission(2, Duration.ofMinutes(1), 100);
    var first = pod.reserve(1);
    var second = pod.reserve(1);
    pod.charge(first);
    pod.release(first);
    pod.release(second);

    var quota = pod.quota(1);
    var expiry =
        redisTemplate.execute(
            new DefaultRedisScript<>("return redis.call('PEXPIRETIME', KEYS[1])", Long.class),
            List.of("bn:vision:{admission}:user:1"));

    assertThat(expiry).isEqualTo(first.resetAtMillis()).isEqualTo(second.resetAtMillis());
    assertThat(quota.resetsAt().toInstant().toEpochMilli()).isEqualTo(expiry);
    assertThat(quota.resetsAt().getOffset()).isEqualTo(java.time.ZoneOffset.ofHours(9));
    assertThat(quota.resetsAt().toLocalTime()).isEqualTo(java.time.LocalTime.MIDNIGHT);
    assertThat(quota.used()).isOne();
    assertThat(quota.pending()).isZero();
  }

  private static Reservation reserveAvailableSlot(RedisAnalysisAdmission pod, long userId) {
    try {
      return pod.reserve(userId);
    } catch (VisionException e) {
      assertThat(e.getExceptionCode())
          .isEqualTo(VisionExceptionCode.ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED);
      return null;
    }
  }

  private static boolean chargeIfAvailable(RedisAnalysisAdmission pod, Reservation reservation) {
    try {
      pod.charge(reservation);
      return true;
    } catch (VisionException e) {
      assertThat(e.getExceptionCode()).isEqualTo(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
      return false;
    }
  }

  private static <T> List<T> concurrently(List<Callable<T>> tasks) throws Exception {
    var barrier = new CyclicBarrier(tasks.size());
    try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<T>> futures = new ArrayList<>();
      for (var task : tasks) {
        futures.add(
            threads.submit(
                () -> {
                  barrier.await(5, TimeUnit.SECONDS);
                  return task.call();
                }));
      }
      List<T> results = new ArrayList<>();
      for (var future : futures) {
        var result = future.get(10, TimeUnit.SECONDS);
        if (result != null) results.add(result);
      }
      return results;
    }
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
    @DisplayName("실행 중인 분석은 임대 시간 1초가 지나도 자리를 연장해 다른 분석을 거절하고 반납하면 자리가 풀린다")
    void 실행_중인_자리는_연장된다() {
      RedisAnalysisAdmission store = admission(1, Duration.ofSeconds(1), 100);
      Admission running = store.admit(1L);

      await()
          .during(Duration.ofMillis(2500))
          .atMost(Duration.ofSeconds(5))
          .pollInterval(Duration.ofMillis(100))
          .until(() -> store.admit(2L) instanceof Admission.Rejected);
      store.release((Admission.Granted) running);

      assertThat(store.admit(2L)).isInstanceOf(Admission.Granted.class);
    }

    @Test
    @DisplayName("자리를 잡은 Pod가 연장을 멈춘 채 사라지면 임대 시간이 지나 자리가 풀린다")
    void 사라진_Pod의_자리는_임대_시간이_지나면_풀린다() {
      RedisAnalysisAdmission lost = admission(1, Duration.ofSeconds(1), 100);
      RedisAnalysisAdmission other = admission(1, Duration.ofSeconds(1), 100);
      lost.admit(1L);
      Admission blocked = other.admit(2L);

      lost.destroy();

      assertThat(blocked)
          .isEqualTo(new Admission.Rejected(VisionFailureReason.CONCURRENCY_LIMIT_EXCEEDED));
      await()
          .atMost(Duration.ofSeconds(5))
          .pollInterval(Duration.ofMillis(50))
          .until(() -> other.admit(2L) instanceof Admission.Granted);
    }

    @Test
    @DisplayName("임대 시간이 짧은 Pod가 자리를 반납해도 공유 키는 남은 긴 임대가 끝날 때까지 만료되지 않는다")
    void 짧은_임대의_반납이_긴_임대를_지우지_않는다() {
      RedisAnalysisAdmission longLease = admission(2, Duration.ofSeconds(30), 100);
      RedisAnalysisAdmission shortLease = admission(2, Duration.ofSeconds(1), 100);
      longLease.admit(1L);
      Admission brief = shortLease.admit(2L);
      shortLease.release((Admission.Granted) brief);

      await()
          .during(Duration.ofMillis(1500))
          .atMost(Duration.ofSeconds(4))
          .pollInterval(Duration.ofMillis(100))
          .until(() -> Boolean.TRUE.equals(redisTemplate.hasKey("bn:vision:{admission}:slots")));

      assertThat(redisTemplate.getExpire("bn:vision:{admission}:slots", TimeUnit.MILLISECONDS))
          .isGreaterThan(Duration.ofSeconds(20).toMillis());
      assertThat(shortLease.admit(3L)).isInstanceOf(Admission.Granted.class);
      assertThat(shortLease.admit(4L))
          .isEqualTo(new Admission.Rejected(VisionFailureReason.CONCURRENCY_LIMIT_EXCEEDED));
    }

    @Test
    @DisplayName("짧은 임대의 토큰이 한 번 연장된 뒤에도 공유 키는 긴 임대의 만료 시각까지 유지된다")
    void 짧은_임대의_연장이_긴_임대의_만료를_줄이지_않는다() {
      RedisAnalysisAdmission longLease = admission(3, Duration.ofSeconds(30), 100);
      RedisAnalysisAdmission shortLease = admission(3, Duration.ofSeconds(1), 100);
      longLease.admit(1L);
      shortLease.admit(2L);
      String slots = "bn:vision:{admission}:slots";
      Map<String, Double> before = scoresOf(slots);

      // 짧은 임대는 약 333ms마다 연장하므로 점수가 오른 토큰이 생길 때까지 기다린다
      await()
          .atMost(Duration.ofSeconds(4))
          .pollInterval(Duration.ofMillis(50))
          .until(
              () ->
                  scoresOf(slots).entrySet().stream()
                      .anyMatch(
                          e ->
                              before.containsKey(e.getKey())
                                  && e.getValue() > before.get(e.getKey())));

      assertThat(redisTemplate.getExpire(slots, TimeUnit.MILLISECONDS))
          .isGreaterThan(Duration.ofSeconds(20).toMillis());
    }

    @Test
    @DisplayName("1초보다 짧은 관리자 기간도 밀리초로 만료해 기간 안의 두 번째 요청을 거절한다")
    void 초_미만의_관리자_기간을_지킨다() {
      RedisAnalysisAdmission store =
          admission(10, Duration.ofMinutes(2), 1, Duration.ofMillis(800));
      release(store, store.admit(1L));

      Admission withinWindow = store.admit(1L);

      assertThat(withinWindow)
          .isEqualTo(new Admission.Rejected(VisionFailureReason.CALL_LIMIT_EXCEEDED));
      assertThat(redisTemplate.getExpire("bn:vision:{admission}:admin:1", TimeUnit.MILLISECONDS))
          .isBetween(1L, 800L);
      await()
          .atMost(Duration.ofSeconds(3))
          .pollInterval(Duration.ofMillis(50))
          .until(() -> store.admit(1L) instanceof Admission.Granted);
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

    private Map<String, Double> scoresOf(String key) {
      Set<ZSetOperations.TypedTuple<String>> tuples =
          redisTemplate.opsForZSet().rangeWithScores(key, 0, -1);
      Map<String, Double> scores = new HashMap<>();
      if (tuples != null) {
        tuples.forEach(tuple -> scores.put(tuple.getValue(), tuple.getScore()));
      }
      return scores;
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

    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = {
          "null",
          "{\"model\":\"m\",\"usage\":{\"inputTokens\":1,\"outputTokens\":1}}",
          "{\"label\":{\"englishName\":\"A\",\"koreanName\":\"\",\"visibleText\":\"\"},\"model\":\"m\",\"usage\":{\"inputTokens\":1,\"outputTokens\":1}}",
          "{\"label\":{\"bottle\":0,\"labelLegible\":1,\"englishName\":\"A\",\"koreanName\":\"\",\"visibleText\":\"\"},\"model\":\"m\",\"usage\":{\"inputTokens\":1,\"outputTokens\":1}}",
          "{\"label\":{\"bottle\":true,\"labelLegible\":true,\"englishName\":7,\"koreanName\":\"\",\"visibleText\":\"\"},\"model\":\"m\",\"usage\":{\"inputTokens\":1,\"outputTokens\":1}}",
          "{\"label\":{\"bottle\":true,\"labelLegible\":true,\"englishName\":\"A\",\"koreanName\":\"\",\"visibleText\":\"\"},\"model\":\"m\"}"
        })
    @DisplayName("JSON null, 필수 값 누락, 타입이 틀린 판독은 판독 어댑터와 같은 검사로 걸러 없는 것으로 본다")
    void 불완전한_캐시는_미스다(String value) {
      redisTemplate
          .opsForValue()
          .set("bn:vision:label:" + "f".repeat(64) + ":model-a:prompt-1", value);

      assertThat(cache(Duration.ofDays(1)).find(key)).isEmpty();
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
    return admission(maxConcurrent, lease, perAdmin, Duration.ofDays(1));
  }

  private RedisAnalysisAdmission admission(
      int maxConcurrent, Duration lease, int perAdmin, Duration adminWindow) {
    RedisAnalysisAdmission admission =
        new RedisAnalysisAdmission(
            redisTemplate,
            properties(
                new VisionProperties.Limits(maxConcurrent, lease, perAdmin, adminWindow),
                Duration.ofDays(1)));
    admissions.add(admission);
    return admission;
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
        limits,
        new VisionProperties.LabelCache(cacheTtl),
        VisionProperties.PhotoGate.record(),
        new VisionProperties.CandidatePick(true));
  }
}
