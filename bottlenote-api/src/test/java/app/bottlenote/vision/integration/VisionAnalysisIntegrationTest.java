package app.bottlenote.vision.integration;

import static app.bottlenote.vision.fixture.VisionTestPhotos.jpeg;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import app.bottlenote.IntegrationTestSupport;
import app.bottlenote.alcohols.domain.Alcohol;
import app.bottlenote.alcohols.fixture.AlcoholTestFactory;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.dto.request.VisionAnalysisRequest;
import app.bottlenote.vision.fixture.InMemoryVisionPhotoStorage;
import app.bottlenote.vision.service.VisionAnalysisRecordService;
import app.bottlenote.vision.service.VisionAnalysisService;
import app.bottlenote.vision.service.VisionRegistrationService;
import app.external.decision.DecisionClient;
import app.external.decision.fixture.FakeDecisionClient;
import app.external.imagereading.fixture.FakeImageReadingClient;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * api 앱 컨텍스트에서 vision 빈을 그대로 쓰고 외부 모델과 사진 저장소만 Fake로 바꿔 분석, 등록 요청, 기록 삭제를 실행한다. 스키마는 Flyway 전체
 * 마이그레이션으로 만든다.
 */
@Tag("integration")
@DisplayName("[integration] 라벨 사진 분석")
class VisionAnalysisIntegrationTest extends IntegrationTestSupport {
  private static final long ADMIN_ID = 7L;
  private static final String GLENALLACHIE_LABEL =
      """
      {"bottle":true,"labelLegible":true,"englishName":"GlenAllachie 8yo","koreanName":"글렌알라키 8년",
      "visibleText":"AGED 8 YEARS","caskText":"","editionText":"","vintageText":""}
      """;
  private static final String UNKNOWN_LABEL =
      """
      {"bottle":true,"labelLegible":true,"englishName":"Unknown Malt","koreanName":"",
      "visibleText":"","caskText":"","editionText":"","vintageText":""}
      """;

  @Autowired private VisionAnalysisService analysisService;
  @Autowired private VisionRegistrationService registrationService;
  @Autowired private VisionAnalysisRecordService recordService;
  @Autowired private VisionAnalysisRepository analyses;
  @Autowired private VisionRegistrationRepository registrations;
  @Autowired private FakeImageReadingClient imageReadingClient;
  @Autowired private InMemoryVisionPhotoStorage photoStorage;
  @Autowired private AlcoholTestFactory alcoholTestFactory;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private StringRedisTemplate redisTemplate;

  private TransactionTemplate transaction;

  @TestConfiguration(proxyBeanMethods = false)
  static class VisionFakeConfiguration {

    @Bean
    @Primary
    FakeImageReadingClient fakeImageReadingClient() {
      return new FakeImageReadingClient();
    }

    @Bean
    @Primary
    DecisionClient fakeDecisionClient() {
      return new FakeDecisionClient();
    }

    @Bean
    @Primary
    InMemoryVisionPhotoStorage inMemoryVisionPhotoStorage() {
      return new InMemoryVisionPhotoStorage();
    }
  }

  @BeforeEach
  void setUp() {
    // 같은 테스트 사진의 판독 캐시와 한도 카운터가 다른 테스트로 넘어가지 않게 지운다
    redisTemplate.delete(redisTemplate.keys("bn:vision:*"));
    imageReadingClient.clear();
    transaction = new TransactionTemplate(transactionManager);
  }

  @Test
  @DisplayName("api 컨텍스트의 vision 빈으로 사진을 분석해 주류를 확정하고 Flyway 스키마에 기록을 저장한다")
  void 사진을_분석해_기록을_저장한다() {
    Alcohol alcohol =
        alcoholTestFactory.persistAlcohol(
            Alcohol.builder().korName("글렌알라키 8년").engName("GlenAllachie 8yo").age("8"));
    imageReadingClient.willSucceed(GLENALLACHIE_LABEL);

    VisionAnalysisResult result = analyze();

    assertThat(result)
        .isInstanceOfSatisfying(
            VisionAnalysisResult.Matched.class,
            matched -> assertThat(matched.alcohol().alcoholId()).isEqualTo(alcohol.getId()));
    VisionAnalysis saved = analyses.findById(result.report().analysisId()).orElseThrow();
    assertThat(saved.getOutcome()).isEqualTo(VisionOutcome.MATCHED);
    assertThat(saved.getMatchedAlcoholId()).isEqualTo(alcohol.getId());
    assertThat(saved.getGateChoice()).isNull();
    assertThat(photoStorage.find(saved.getPhotoObjectKey())).isPresent();
  }

  @Test
  @DisplayName("호출한 쪽의 트랜잭션이 롤백돼도 분석 기록은 따로 커밋돼 남는다")
  void 호출자_트랜잭션과_분석_기록을_분리한다() {
    imageReadingClient.willSucceed(UNKNOWN_LABEL);

    Long analysisId =
        transaction.execute(
            status -> {
              status.setRollbackOnly();
              return analyze().report().analysisId();
            });

    assertThat(analyses.findById(analysisId)).isPresent();
  }

  @Test
  @DisplayName("호출한 쪽의 트랜잭션 안에서 지워도 기록 삭제가 먼저 커밋된 뒤 사진을 지운다")
  void 호출자_트랜잭션_안에서_기록을_지운다() {
    imageReadingClient.willSucceed(UNKNOWN_LABEL);
    Long analysisId = analyze().report().analysisId();
    String photoKey = analyses.findById(analysisId).orElseThrow().getPhotoObjectKey();

    transaction.executeWithoutResult(
        status -> {
          recordService.delete(analysisId);
          status.setRollbackOnly();
        });

    assertThat(analyses.findById(analysisId)).isEmpty();
    assertThat(photoStorage.find(photoKey)).isEmpty();
  }

  @Test
  @DisplayName("등록 요청을 만든 분석 기록을 지우면 요청과 사진은 남는다")
  void 등록_요청이_쓰는_사진은_남긴다() {
    imageReadingClient.willSucceed(UNKNOWN_LABEL);
    Long analysisId = analyze().report().analysisId();
    String photoKey = analyses.findById(analysisId).orElseThrow().getPhotoObjectKey();
    Long registrationId = registrationService.request(analysisId).id();

    recordService.delete(analysisId);

    assertThat(analyses.findById(analysisId)).isEmpty();
    assertThat(registrationService.request(analysisId).id()).isEqualTo(registrationId);
    assertThat(photoStorage.find(photoKey)).isPresent();
  }

  @Test
  @DisplayName("같은 분석에 등록 요청이 겹치면 두 요청이 같은 등록 ID를 받고 한 행만 남는다")
  void 겹친_등록_요청은_같은_요청을_돌려받는다() throws Exception {
    imageReadingClient.willSucceed(UNKNOWN_LABEL);
    Long analysisId = analyze().report().analysisId();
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

  private VisionAnalysisResult analyze() {
    return analysisService.analyze(new VisionAnalysisRequest(ADMIN_ID, jpeg(400, 200)));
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
