package app.bottlenote.vision.service;

import static app.bottlenote.vision.fixture.VisionTestPhotos.heic;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.alcohols.fixture.FakeAlcoholLabelCandidateFacade;
import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.dto.request.VisionAnalysisRequest;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.fixture.FakeCandidatePicker;
import app.bottlenote.vision.fixture.FakeLabelReader;
import app.bottlenote.vision.fixture.FakePhotoGate;
import app.bottlenote.vision.fixture.FakeUserAnalysisAdmission;
import app.bottlenote.vision.fixture.InMemoryVisionPhotoStorage;
import app.bottlenote.vision.repository.RedisAnalysisAdmission;
import app.bottlenote.vision.repository.RedisLabelReadingCache;
import app.bottlenote.vision.service.photo.PhotoPreprocessor;
import app.bottlenote.vision.support.VisionDatabaseTestSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.redis.testcontainers.RedisContainer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.utility.DockerImageName;

/**
 * 운영 단계 구현을 실제 Redis와 MySQL에 연결하고, 외부 모델·카탈로그·사진 저장소만 Fake로 바꿔 분석 전체를 실행한다.
 *
 * <p>잠금과 커밋 순서를 확인해야 하므로 테스트 트랜잭션 없이 실행하고 테스트마다 테이블을 비운다.
 */
@Tag("integration")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("[integration] 라벨 사진 분석 파이프라인")
class VisionAnalysisPipelineIntegrationTest extends VisionDatabaseTestSupport {
  private static final long ADMIN_ID = 7L;
  private static final BottleLabel LABEL =
      new BottleLabel(true, true, "GlenAllachie 8yo", "글렌알라키 8년", "AGED 8 YEARS", "", "", "");
  private static final RedisContainer REDIS =
      new RedisContainer(DockerImageName.parse("redis:7.0.12"));

  static {
    REDIS.start();
  }

  @Autowired VisionAnalysisRepository analyses;
  @Autowired VisionRegistrationRepository registrations;
  @Autowired PlatformTransactionManager transactionManager;
  @Autowired JdbcTemplate jdbcTemplate;

  private final FakePhotoGate gate = new FakePhotoGate();
  private final FakeLabelReader reader = new FakeLabelReader();
  private final FakeAlcoholLabelCandidateFacade catalog = new FakeAlcoholLabelCandidateFacade();
  private final InMemoryVisionPhotoStorage storage = new InMemoryVisionPhotoStorage();
  private LettuceConnectionFactory connectionFactory;
  private StringRedisTemplate redisTemplate;
  private TransactionTemplate transaction;
  private VisionAnalysisRecordService recordService;
  private VisionRegistrationService registrationService;
  private VisionAnalysisService service;
  private RedisAnalysisAdmission admission;

  @BeforeEach
  void setUp() {
    connectionFactory =
        new LettuceConnectionFactory(
            new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getFirstMappedPort()));
    connectionFactory.afterPropertiesSet();
    redisTemplate = new StringRedisTemplate(connectionFactory);
    redisTemplate.afterPropertiesSet();
    redisTemplate.getConnectionFactory().getConnection().serverCommands().flushDb();

    VisionProperties properties =
        new VisionProperties(
            new VisionProperties.Limits(2, Duration.ofMinutes(2), 3, Duration.ofDays(1)),
            new VisionProperties.LabelCache(Duration.ofDays(7)),
            VisionProperties.PhotoGate.record(),
            new VisionProperties.CandidatePick(true));
    transaction = new TransactionTemplate(transactionManager);
    admission = new RedisAnalysisAdmission(redisTemplate, properties);
    recordService =
        new VisionAnalysisRecordService(storage, analyses, registrations, transactionManager);
    registrationService = new VisionRegistrationService(analyses, registrations);
    service =
        new VisionAnalysisService(
            admission,
            new PhotoPreprocessor(),
            new LabelReadingStage(
                new RedisLabelReadingCache(redisTemplate, new ObjectMapper(), properties),
                gate,
                reader,
                properties,
                VisionPipeline.GATE_EXECUTOR),
            new LabelMatchingStage(new CandidateLookup(catalog)),
            new CandidatePickStage(new FakeCandidatePicker(), properties),
            recordService);
  }

  @AfterEach
  void tearDown() {
    // Spring 밖에서 만든 객체라 연장 스레드를 직접 멈춘 뒤 Redis 연결을 닫는다
    admission.destroy();
    connectionFactory.destroy();
    jdbcTemplate.update("DELETE FROM vision_registration_requests");
    jdbcTemplate.update("DELETE FROM vision_analyses");
  }

  @Test
  @DisplayName("캐시 적중으로 모델을 건너뛴 요청이 차감 중 만료되면 저장을 롤백하고 사진과 차감을 복구한다")
  void 커밋_전_만료를_복구한다() {
    reader.reads(LABEL);
    var first = analyze();
    var clock = new AtomicLong();
    var session = new VisionAnalysisSession(VisionAnalysisObserver.NONE, clock::get);
    var limit =
        new FakeUserAnalysisAdmission() {
          @Override
          public void charge(Reservation reservation) {
            super.charge(reservation);
            clock.set(TimeUnit.SECONDS.toNanos(10));
          }
        };
    var userService = new UserVisionService(limit, service);
    assertThatThrownBy(() -> userService.analyze(1, heic(), session))
        .isInstanceOfSatisfying(
            VisionException.class,
            e -> assertThat(e.getExceptionCode()).isEqualTo(VisionExceptionCode.ANALYSIS_TIMEOUT));
    assertThat(reader.callCount()).isOne();
    assertThat(jdbcTemplate.queryForList("SELECT id FROM vision_analyses", Long.class))
        .containsExactly(first.report().analysisId());
    assertThat(storage.count()).isOne();
    assertThat(session.charged()).isFalse();
    assertThat(userService.quota(1).remaining()).isEqualTo(10);
    assertThat(userService.quota(1).pending()).isZero();
  }

  @Test
  @DisplayName("모델을 호출하지 않은 캐시 분석의 차감에 실패하면 새 분석과 사진을 남기지 않는다")
  void 캐시_차감_실패시_분석과_사진을_정리한다() {
    reader.reads(LABEL);
    var first = analyze();
    var limit = new FakeUserAnalysisAdmission();
    limit.failCharge();
    var userService = new UserVisionService(limit, service);

    assertThatThrownBy(() -> userService.analyze(1, heic()))
        .isInstanceOfSatisfying(
            VisionException.class,
            e ->
                assertThat(e.getExceptionCode())
                    .isEqualTo(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE));

    assertThat(reader.callCount()).isOne();
    assertThat(gate.callCount()).isOne();
    assertThat(jdbcTemplate.queryForList("SELECT id FROM vision_analyses", Long.class))
        .containsExactly(first.report().analysisId());
    var original = analyses.findById(first.report().analysisId()).orElseThrow();
    assertThat(storage.find(original.getPhotoObjectKey())).isPresent();
    assertThat(storage.count()).isOne();
    assertThat(userService.quota(1).remaining()).isEqualTo(10);
  }

  @Test
  @DisplayName("HEIC 사진을 분석해 확정하고 기록을 남기며, 같은 사진은 Redis 판독 캐시로 다시 분석한다")
  void HEIC_사진을_분석하고_같은_사진은_캐시로_다시_분석한다() {
    reader.reads(LABEL);
    catalog.respond(
        new AlcoholLabelSearchInfo(List.of("glenallachie", "글렌알라키"), 8),
        List.of(new AlcoholLabelCandidateItem(279L, "글렌알라키 8년", "GlenAllachie 8yo", "8", null)));

    VisionAnalysisResult first = analyze();
    VisionAnalysisResult second = analyze();

    assertThat(first).isInstanceOf(VisionAnalysisResult.Matched.class);
    assertThat(second).isInstanceOf(VisionAnalysisResult.Matched.class);
    assertThat(reader.callCount()).isEqualTo(1);
    VisionAnalysis firstRecord = analyses.findById(first.report().analysisId()).orElseThrow();
    VisionAnalysis secondRecord = analyses.findById(second.report().analysisId()).orElseThrow();
    assertThat(firstRecord.getOutcome()).isEqualTo(VisionOutcome.MATCHED);
    assertThat(firstRecord.getPhotoWidth()).isEqualTo(1800);
    assertThat(firstRecord.getPhotoHeight()).isEqualTo(900);
    assertThat(firstRecord.isLabelCacheHit()).isFalse();
    assertThat(secondRecord.isLabelCacheHit()).isTrue();
    assertThat(secondRecord.getPhotoFingerprint()).isEqualTo(firstRecord.getPhotoFingerprint());
    assertThat(redisTemplate.opsForZSet().size("bn:vision:{admission}:slots")).isZero();
  }

  @Test
  @DisplayName("관리자별 한도를 넘으면 모델을 호출하지 않고 거절한다")
  void 관리자별_한도를_넘으면_거절한다() {
    reader.reads(LABEL);
    for (int i = 0; i < 3; i++) {
      analyze();
    }

    VisionAnalysisResult rejected = analyze();

    assertThat(rejected)
        .isInstanceOfSatisfying(
            VisionAnalysisResult.Failed.class,
            failed ->
                assertThat(failed.reason()).isEqualTo(VisionFailureReason.CALL_LIMIT_EXCEEDED));
    assertThat(rejected.report().analysisId()).isNull();
    assertThat(reader.callCount()).isEqualTo(1);
  }

  @Nested
  @DisplayName("사진 삭제 규칙")
  class PhotoDeletion {

    @Test
    @DisplayName("등록 요청이 없는 분석 기록을 지우면 커밋 뒤에 사진도 지운다")
    void 요청이_없으면_사진을_지운다() {
      Long analysisId = noMatchAnalysis();
      String photoKey = photoKeyOf(analysisId);

      recordService.delete(analysisId);

      assertThat(analyses.findById(analysisId)).isEmpty();
      assertThat(storage.find(photoKey)).isEmpty();
    }

    @Test
    @DisplayName("등록 요청을 만든 뒤 분석 기록을 지우면 요청과 사진은 남는다")
    void 요청이_있으면_사진을_남긴다() {
      Long analysisId = noMatchAnalysis();
      String photoKey = photoKeyOf(analysisId);
      transaction.executeWithoutResult(status -> registrationService.request(analysisId));

      recordService.delete(analysisId);

      assertThat(analyses.findById(analysisId)).isEmpty();
      assertThat(registrations.findByAnalysisId(analysisId))
          .hasValueSatisfying(request -> assertThat(request.getLabel()).isEqualTo(LABEL));
      assertThat(storage.find(photoKey)).isPresent();
    }

    @Test
    @DisplayName("같은 분석에 등록 요청이 겹치면 뒤의 요청이 앞의 요청을 기다렸다가 같은 등록 ID를 받고 한 행만 남는다")
    void 겹친_등록_요청은_같은_요청을_돌려받는다() throws Exception {
      Long analysisId = noMatchAnalysis();
      CountDownLatch locked = new CountDownLatch(1);
      CountDownLatch proceed = new CountDownLatch(1);

      CompletableFuture<Long> first =
          CompletableFuture.supplyAsync(
              () ->
                  transaction.execute(
                      status -> {
                        Long id = registrationService.request(analysisId).id();
                        locked.countDown();
                        awaitLatch(proceed);
                        return id;
                      }));
      awaitLatch(locked);
      // 상위 트랜잭션이 먼저 일반 조회로 스냅샷을 만든 경우에도 앞의 요청을 봐야 한다
      CompletableFuture<Long> second =
          CompletableFuture.supplyAsync(
              () ->
                  transaction.execute(
                      status -> {
                        registrations.findByAnalysisId(analysisId);
                        return registrationService.request(analysisId).id();
                      }));
      awaitLockWait();
      proceed.countDown();

      assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(first.get(10, TimeUnit.SECONDS));
      assertThat(
              jdbcTemplate.queryForObject(
                  "SELECT COUNT(*) FROM vision_registration_requests WHERE analysis_id = ?",
                  Long.class,
                  analysisId))
          .isEqualTo(1L);
    }

    @Test
    @DisplayName("본인 등록용 조회가 분석 행을 잠그면 삭제는 잠금을 반납할 때까지 기다린다")
    void 본인_등록_조회가_삭제와_같은_행을_잠근다() throws Exception {
      Long id = noMatchAnalysis();
      jdbcTemplate.update(
          "UPDATE vision_analyses SET create_principal_type = 'USER', create_principal_id = 42 WHERE id = ?",
          id);
      assertThat(analyses.findUserDetail(42, id).orElseThrow().requested()).isFalse();
      var locked = new CountDownLatch(1);
      var proceed = new CountDownLatch(1);
      var registering =
          CompletableFuture.runAsync(
              () ->
                  transaction.executeWithoutResult(
                      status -> {
                        var row =
                            analyses.findUserRegistrationSourceForUpdate(42, id).orElseThrow();
                        assertThat(row.label()).isEqualTo(LABEL);
                        locked.countDown();
                        awaitLatch(proceed);
                        registrationService.requestForUser(42, id);
                      }));
      awaitLatch(locked);
      var deleting = CompletableFuture.runAsync(() -> recordService.delete(id));
      try {
        awaitLockWait();
      } finally {
        proceed.countDown();
      }
      registering.get(10, TimeUnit.SECONDS);
      deleting.get(10, TimeUnit.SECONDS);
      assertThat(registrations.findByAnalysisId(id)).isPresent();
      assertThat(analyses.findUserDetail(42, id)).isEmpty();
      assertThat(storage.count()).isOne();
    }

    @Test
    @DisplayName("등록 요청이 분석 행을 잠근 동안 삭제는 기다렸다가 요청을 보고 사진을 남긴다")
    void 요청_중인_분석의_삭제는_기다렸다가_사진을_남긴다() throws Exception {
      Long analysisId = noMatchAnalysis();
      String photoKey = photoKeyOf(analysisId);
      CountDownLatch locked = new CountDownLatch(1);
      CountDownLatch proceed = new CountDownLatch(1);

      CompletableFuture<Void> requesting =
          CompletableFuture.runAsync(
              () ->
                  transaction.executeWithoutResult(
                      status -> {
                        registrationService.request(analysisId);
                        locked.countDown();
                        awaitLatch(proceed);
                      }));
      awaitLatch(locked);
      CompletableFuture<Void> deleting =
          CompletableFuture.runAsync(() -> recordService.delete(analysisId));
      awaitLockWait();
      proceed.countDown();
      requesting.get(10, TimeUnit.SECONDS);
      deleting.get(10, TimeUnit.SECONDS);

      assertThat(registrations.findByAnalysisId(analysisId)).isPresent();
      assertThat(storage.find(photoKey)).isPresent();
    }

    @Test
    @DisplayName("삭제가 분석 행을 잠근 동안 등록 요청은 기다렸다가 분석이 없다고 거절한다")
    void 삭제_중인_분석에는_요청을_만들지_않는다() throws Exception {
      Long analysisId = noMatchAnalysis();
      CountDownLatch locked = new CountDownLatch(1);
      CountDownLatch proceed = new CountDownLatch(1);

      CompletableFuture<Void> deleting =
          CompletableFuture.runAsync(
              () ->
                  transaction.executeWithoutResult(
                      status -> {
                        analyses.delete(analyses.findByIdForUpdate(analysisId).orElseThrow());
                        locked.countDown();
                        awaitLatch(proceed);
                      }));
      awaitLatch(locked);
      CompletableFuture<Void> requesting =
          CompletableFuture.runAsync(
              () -> transaction.executeWithoutResult(s -> registrationService.request(analysisId)));
      awaitLockWait();
      proceed.countDown();
      deleting.get(10, TimeUnit.SECONDS);

      assertThatThrownBy(() -> requesting.get(10, TimeUnit.SECONDS))
          .hasCauseInstanceOf(VisionException.class)
          .cause()
          .satisfies(
              e ->
                  assertThat(((VisionException) e).getExceptionCode())
                      .isEqualTo(VisionExceptionCode.ANALYSIS_NOT_FOUND));
      assertThat(registrations.findByAnalysisId(analysisId)).isEmpty();
    }

    @Test
    @DisplayName("사진 객체를 지우지 못하면 기록은 지워지고 사진 객체는 남는다")
    void 사진_삭제_실패는_기록_삭제를_되돌리지_않는다() {
      Long analysisId = noMatchAnalysis();
      String photoKey = photoKeyOf(analysisId);
      storage.failDelete();

      recordService.delete(analysisId);

      assertThat(analyses.findById(analysisId)).isEmpty();
      assertThat(storage.find(photoKey)).isPresent();
    }

    private Long noMatchAnalysis() {
      reader.reads(LABEL);
      VisionAnalysisResult result = analyze();
      assertThat(result).isInstanceOf(VisionAnalysisResult.NoMatch.class);
      return result.report().analysisId();
    }

    private String photoKeyOf(Long analysisId) {
      return analyses.findById(analysisId).orElseThrow().getPhotoObjectKey();
    }

    // 고정 시간 대신 다른 트랜잭션이 실제로 행 잠금을 기다리기 시작했는지 확인한다
    private void awaitLockWait() {
      await()
          .atMost(Duration.ofSeconds(10))
          .pollInterval(Duration.ofMillis(20))
          .until(
              () ->
                  jdbcTemplate.queryForObject(
                          "SELECT COUNT(*) FROM information_schema.innodb_trx"
                              + " WHERE trx_state = 'LOCK WAIT'",
                          Long.class)
                      > 0);
    }

    private static void awaitLatch(CountDownLatch latch) {
      try {
        assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(e);
      }
    }
  }

  private VisionAnalysisResult analyze() {
    return service.analyze(new VisionAnalysisRequest(ADMIN_ID, heic()));
  }
}
