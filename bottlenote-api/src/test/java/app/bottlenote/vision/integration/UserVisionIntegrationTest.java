package app.bottlenote.vision.integration;

import static app.bottlenote.vision.fixture.VisionTestPhotos.jpeg;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import app.bottlenote.IntegrationTestSupport;
import app.bottlenote.alcohols.domain.Alcohol;
import app.bottlenote.alcohols.fixture.AlcoholTestFactory;
import app.bottlenote.common.constant.AuditPrincipalType;
import app.bottlenote.common.file.ServerFileViewUrlProvider;
import app.bottlenote.operation.utils.TestContainersConfig;
import app.bottlenote.vision.domain.UserAnalysisAdmission;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.fixture.InMemoryVisionPhotoStorage;
import app.bottlenote.vision.service.VisionRegistrationService;
import app.external.decision.dto.response.DecisionAnswer;
import app.external.decision.dto.response.DecisionFailureType;
import app.external.decision.dto.response.DecisionResult;
import app.external.decision.dto.response.DecisionUsage;
import app.external.decision.fixture.FakeDecisionClient;
import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.imagereading.dto.response.ImageReadingFailureType;
import app.external.imagereading.dto.response.ImageReadingResult;
import app.external.imagereading.fixture.FakeImageReadingClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

// 테스트 프로필은 운영 application.yml의 multipart 한도를 상속하지 않는다.
@TestPropertySource(
    properties = {
      "spring.servlet.multipart.max-file-size=5MB",
      "spring.servlet.multipart.max-request-size=6MB",
      "bottlenote.observability.visitor-telemetry.enabled=true"
    })
@Tag("integration")
@DisplayName("[integration] 사용자 라벨 분석")
class UserVisionIntegrationTest extends IntegrationTestSupport {
  private static final String ANALYSES = "/api/v1/vision/analyses";
  private static final String REGISTRATIONS = "/api/v1/vision/registration-requests";
  private static final String GLEN =
      """
      {"bottle":true,"labelLegible":true,"englishName":"GlenAllachie 8yo","koreanName":"글렌알라키 8년","visibleText":"AGED 8 YEARS","caskText":"","editionText":"","vintageText":""}
      """;
  @Autowired AlcoholTestFactory alcohols;
  @Autowired VisionRegistrationRepository registrations;
  @Autowired VisionRegistrationService registrationService;
  @Autowired JdbcTemplate jdbc;
  @Autowired S3Client minio;
  private static final String QUOTA = "/api/v1/vision/quota";
  private static final String LABEL =
      """
      {"bottle":true,"labelLegible":true,"englishName":"QuantumTestMalt","koreanName":"","visibleText":""}
      """;
  @Autowired BlockingReader reader;
  @Autowired FakeDecisionClient decision;
  @Autowired InMemoryVisionPhotoStorage storage;
  @Autowired VisionAnalysisRepository analyses;
  @Autowired UserAnalysisAdmission admission;
  @Autowired StringRedisTemplate redis;
  private String bearer;
  private final byte[] photo = jpeg(300, 200);

  static class BlockingReader extends FakeImageReadingClient {
    volatile CountDownLatch hold;
    volatile CountDownLatch interrupted;

    @Override
    public ImageReadingResult read(ImageReadingRequest request, Runnable beforeSend) {
      var result = super.read(request, beforeSend);
      var barrier = hold;
      if (barrier != null) {
        try {
          if (!barrier.await(25, TimeUnit.SECONDS)) throw new AssertionError("판독 대기 시간 초과");
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          interrupted.countDown();
        }
      }
      // 취소 요청 뒤 정상 응답이 늦게 도착해도 저장하지 않아야 한다.
      return result;
    }
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Fakes {
    @Bean
    @Primary
    ServerFileViewUrlProvider testPhotoUrls(S3Presigner signer) {
      return new ServerFileViewUrlProvider(signer, TestContainersConfig.getTestBucket());
    }

    @Bean
    @Primary
    FakeDecisionClient fakeDecisionClient() {
      return new FakeDecisionClient();
    }

    @Bean
    @Primary
    BlockingReader fakeImageReadingClient() {
      return new BlockingReader();
    }

    @Bean
    @Primary
    InMemoryVisionPhotoStorage photoStorage() {
      return new InMemoryVisionPhotoStorage();
    }
  }

  @BeforeEach
  void setUp() {
    redis.delete(redis.keys("bn:vision:*"));
    reader.hold = null;
    reader.interrupted = new CountDownLatch(1);
    reader.clear();
    decision.clear();
    storage.allowStore();
    bearer = "Bearer " + getToken();
  }

  @Test
  @DisplayName("로그인하지 않으면 다섯 API를 모두 거절하고 분석을 시작하지 않는다")
  void 인증을_요구한다() throws Exception {
    mockMvcTester
        .post()
        .uri(ANALYSES + "/stream")
        .accept(MediaType.TEXT_EVENT_STREAM)
        .multipart()
        .file("photo", photo)
        .exchange()
        .assertThat()
        .hasStatus(401);
    mockMvcTester.get().uri(ANALYSES + "/1").exchange().assertThat().hasStatus(401);
    mockMvcTester
        .post()
        .uri(REGISTRATIONS)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"analysisId\":1}")
        .exchange()
        .assertThat()
        .hasStatus(401);
    mockMvcTester.get().uri(QUOTA).exchange().assertThat().hasStatus(401);
    mockMvcTester
        .post()
        .uri(ANALYSES)
        .multipart()
        .file("photo", photo)
        .exchange()
        .assertThat()
        .hasStatus(401);
    assertThat(reader.callCount()).isZero();
    assertThat(decision.requests()).isEmpty();
    assertThat(remaining()).isEqualTo(10);
  }

  @Test
  @DisplayName("사용자의 정규화 사진과 분석을 저장하고 캐시 성공도 한 장씩 센다")
  void 캐시_성공도_차감한다() throws Exception {
    reader.willSucceed(LABEL);
    var first = upload(photo);
    first.assertThat().hasStatusOk();
    var data = body(first).path("data");
    assertThat(data.path("outcome").asText()).isEqualTo("NO_MATCH");
    assertThat(data.has("stages") || data.has("llmCalls") || data.has("photoUrl")).isFalse();
    var saved = analyses.findById(data.path("analysisId").asLong()).orElseThrow();
    assertThat(saved.getCreatePrincipal().getId()).isEqualTo(getTokenUserId());
    assertThat(saved.getCreatePrincipal().getType()).isEqualTo(AuditPrincipalType.USER);
    assertThat(storage.find(saved.getPhotoObjectKey())).isPresent();
    for (int i = 1; i < 10; i++) upload(photo).assertThat().hasStatusOk();
    assertThat(remaining()).isZero();
    error(upload(jpeg(250, 150)), 429, "DAILY_ANALYSIS_LIMIT_EXCEEDED", false);
    assertThat(reader.callCount()).isOne();
    assertThat(decision.requests()).hasSize(1);
  }

  @Test
  @DisplayName("업로드와 전처리에서 거절한 사진은 횟수를 쓰지 않는다")
  void 업로드를_거절한다() throws Exception {
    error(
        mockMvcTester
            .post()
            .uri(ANALYSES)
            .header("Authorization", bearer)
            .contentType("application/json")
            .content("{}")
            .exchange(),
        400,
        "PHOTO_REQUIRED",
        false);
    error(upload(new byte[0]), 400, "PHOTO_REQUIRED", false);
    error(
        mockMvcTester
            .post()
            .uri(ANALYSES)
            .header("Authorization", bearer)
            .multipart()
            .file("photo", photo)
            .file("photo", photo)
            .exchange(),
        400,
        "PHOTO_SINGLE_REQUIRED",
        false);
    error(
        upload(app.bottlenote.vision.fixture.VisionTestPhotos.withDeclaredSize(photo, 10001, 100)),
        413,
        "PHOTO_RESOLUTION_EXCEEDED",
        false);
    error(upload(new byte[] {1, 2}), 415, "PHOTO_UNSUPPORTED_FORMAT", false);
    error(upload(new byte[] {-1, -40, -1, 0}), 422, "PHOTO_DECODE_FAILED", false);
    error(
        upload(java.util.Arrays.copyOf(photo, 4 * 1024 * 1024 + 1)), 413, "PHOTO_TOO_LARGE", false);
    assertThat(reader.callCount()).isZero();
    assertThat(remaining()).isEqualTo(10);
  }

  @Test
  @DisplayName("모델 설정 오류는 미차감하고 Decision만 전송했거나 판독이 타임아웃이면 차감한다")
  void 최초_전송으로_차감한다() throws Exception {
    error(upload(photo), 503, "LABEL_READER_NOT_CONFIGURED", false);
    assertThat(remaining()).isEqualTo(10);
    decision.willReturn(DecisionResult.Failure.of(DecisionFailureType.TIMEOUT, "timeout"));
    error(upload(photo), 503, "LABEL_READER_NOT_CONFIGURED", true);
    assertThat(remaining()).isEqualTo(9);
    reader.willFail(ImageReadingFailureType.TIMEOUT);
    error(upload(photo), 503, "LABEL_READER_UNAVAILABLE", true);
    assertThat(remaining()).isEqualTo(8);
  }

  @Test
  @DisplayName("같은 사진 저장 실패도 캐시만 사용한 경우에만 복구한다")
  void 사진_저장_실패를_구분한다() throws Exception {
    reader.willSucceed(LABEL);
    storage.failStore();
    error(upload(photo), 503, "PHOTO_STORAGE_FAILED", true);
    error(upload(photo), 503, "PHOTO_STORAGE_FAILED", false);
    assertThat(reader.callCount()).isOne();
    assertThat(remaining()).isEqualTo(9);
  }

  @Test
  @DisplayName("동시 실행 한도에 막히면 일일 소진과 다른 코드를 반환한다")
  void 서버_혼잡을_구분한다() throws Exception {
    var a = admission.reserve(5001);
    var b = admission.reserve(5002);
    try {
      error(upload(photo), 429, "ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED", false);
      assertThat(remaining()).isEqualTo(10);
      assertThat(reader.callCount()).isZero();
    } finally {
      admission.release(a);
      admission.release(b);
    }
  }

  @Test
  @DisplayName("파일을 읽다 예외가 나면 내부 오류 원문과 미확인 차감 여부를 노출하지 않는다")
  void 내부_오류를_노출하지_않는다() throws Exception {
    var broken =
        new org.springframework.mock.web.MockMultipartFile("photo", photo) {
          @Override
          public byte[] getBytes() throws java.io.IOException {
            throw new java.io.IOException("internal file location");
          }
        };
    var result =
        mockMvcTester
            .post()
            .uri(ANALYSES)
            .header("Authorization", bearer)
            .multipart()
            .file(broken)
            .exchange();
    result.assertThat().hasStatus(500);
    var json = body(result);
    assertThat(json.at("/errors/0/code").asText()).isEqualTo("UNKNOWN_ERROR");
    assertThat(json.at("/errors/0/message").asText()).isEqualTo("서버 내부 오류가 발생했습니다.");
    assertThat(json.at("/meta/charged").isMissingNode()).isTrue();
    assertThat(json.toString()).doesNotContain("internal file location");
    assertThat(remaining()).isEqualTo(10);
  }

  @LocalServerPort int port;

  private HttpRequest streamRequest(byte[] bytes) {
    var payload =
        HttpRequest.BodyPublishers.concat(
            HttpRequest.BodyPublishers.ofString(
                "--photoBoundary\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"test.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n"),
            HttpRequest.BodyPublishers.ofByteArray(bytes),
            HttpRequest.BodyPublishers.ofString("\r\n--photoBoundary--\r\n"));
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + ANALYSES + "/stream"))
        .timeout(Duration.ofSeconds(15))
        .header("Authorization", bearer)
        .header("Accept", "text/event-stream")
        .header("Content-Type", "multipart/form-data; boundary=photoBoundary")
        .POST(payload)
        .build();
  }

  @Test
  @DisplayName("실제 HTTP 연결에서 판독을 마치기 전에 두 이벤트를 받고 저장 후 완료하며 캐시 적중 시 판독을 생략한다")
  void 판독_중에_진행을_전송한다() throws Exception {
    reader.willSucceed(LABEL);
    var hold = new CountDownLatch(1);
    reader.hold = hold;
    try (var client = HttpClient.newHttpClient()) {
      try {
        var response =
            client
                .sendAsync(streamRequest(photo), HttpResponse.BodyHandlers.ofLines())
                .get(7, TimeUnit.SECONDS);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElseThrow())
            .startsWith("text/event-stream");
        try (var body = response.body()) {
          var lines = body.filter(line -> !line.isBlank()).iterator();
          assertThat(lines.next()).isEqualTo("event:progress");
          assertThat(lines.next()).isEqualTo("data:{\"stage\":\"CHECKING_PHOTO\"}");
          assertThat(lines.next()).isEqualTo("event:progress");
          assertThat(lines.next()).isEqualTo("data:{\"stage\":\"READING_LABEL\"}");
          assertThat(lines.next()).isEqualTo(":keep-alive");
          hold.countDown();
          assertThat(lines.next()).isEqualTo("event:progress");
          assertThat(lines.next()).isEqualTo("data:{\"stage\":\"MATCHING\"}");
          assertThat(lines.next()).isEqualTo("event:progress");
          assertThat(lines.next()).isEqualTo("data:{\"stage\":\"FINALIZING\"}");
          assertThat(lines.next()).isEqualTo("event:completed");
          var result = mapper.readTree(lines.next().substring(5));
          assertThat(result.path("outcome").asText()).isEqualTo("NO_MATCH");
          assertThat(decision.requests()).isEmpty();
          assertThat(result.at("/quota/remaining").asInt()).isEqualTo(9);
          detail(result.path("analysisId").asLong(), bearer).assertThat().hasStatusOk();
          assertThat(lines.hasNext()).isFalse();
        }
      } finally {
        hold.countDown();
      }
      var cached = client.send(streamRequest(photo), HttpResponse.BodyHandlers.ofString());
      assertThat(cached.body()).contains("event:completed").doesNotContain("READING_LABEL");
      assertThat(reader.callCount()).isOne();
      assertThat(remaining()).isEqualTo(8);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  @DisplayName("10초가 지나면 대기 중인 모델을 중단하고 실제 전송 여부에 맞는 타임아웃을 한 번 보낸다")
  void 분석_시간을_제한한다(boolean sent) throws Exception {
    if (sent) reader.willSucceed(LABEL);
    var hold = new CountDownLatch(1);
    reader.hold = hold;
    int stored = storage.count();
    int records = jdbc.queryForObject("SELECT COUNT(*) FROM vision_analyses", Integer.class);
    try (var client = HttpClient.newHttpClient()) {
      long started = System.nanoTime();
      var response =
          client
              .sendAsync(streamRequest(photo), HttpResponse.BodyHandlers.ofString())
              .get(14, TimeUnit.SECONDS);
      assertThat(Duration.ofNanos(System.nanoTime() - started))
          .isGreaterThanOrEqualTo(Duration.ofSeconds(10));
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body())
          .contains("READING_LABEL", ":keep-alive")
          .containsOnlyOnce("event:error")
          .doesNotContain("event:completed", "MATCHING", "FINALIZING");
      var data = mapper.readTree(response.body().split("event:error\ndata:")[1]);
      assertThat(data.path("code").asInt()).isEqualTo(504);
      assertThat(data.at("/errors/0/code").asText()).isEqualTo("ANALYSIS_TIMEOUT");
      assertThat(data.at("/meta/charged").isBoolean()).isTrue();
      assertThat(data.at("/meta/charged").booleanValue()).isEqualTo(sent);
      assertThat(reader.interrupted.await(2, TimeUnit.SECONDS)).isTrue();
      await()
          .atMost(Duration.ofSeconds(3))
          .untilAsserted(
              () -> {
                assertThat(admission.quota(getTokenUserId()).pending()).isZero();
                assertThat(remaining()).isEqualTo(sent ? 9 : 10);
              });
      assertThat(storage.count()).isEqualTo(stored);
      assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM vision_analyses", Integer.class))
          .isEqualTo(records);
    } finally {
      hold.countDown();
    }
  }

  @Test
  @DisplayName("스트림을 열기 전 입력 오류는 JSON으로, 이후 판독 실패는 차감 정보가 있는 error로 끝낸다")
  void 스트림_오류를_구분한다() throws Exception {
    var invalid =
        mockMvcTester
            .post()
            .uri(ANALYSES + "/stream")
            .header("Authorization", bearer)
            .accept(MediaType.TEXT_EVENT_STREAM)
            .multipart()
            .file("photo", new byte[0])
            .exchange();
    error(invalid, 400, "PHOTO_REQUIRED", false);
    reader.willFail(ImageReadingFailureType.TIMEOUT);
    try (var client = HttpClient.newHttpClient()) {
      var response = client.send(streamRequest(photo), HttpResponse.BodyHandlers.ofString());
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).containsOnlyOnce("event:error").doesNotContain("event:completed");
      var error = mapper.readTree(response.body().split("event:error\\ndata:")[1]);
      assertThat(error.at("/errors/0/code").asText()).isEqualTo("LABEL_READER_UNAVAILABLE");
      assertThat(error.at("/meta/charged").asBoolean()).isTrue();
      assertThat(remaining()).isEqualTo(9);
    }
  }

  @Test
  @DisplayName("스트림에서만 Decision 원점수를 내림차순으로 보내고 기존 분석과 상세 조회는 점수를 노출하지 않는다")
  void 스트림에서만_후보_점수를_반환한다() throws Exception {
    alcohols.persistAlcohol(Alcohol.builder().korName("글렌알라키 셰리").engName("GlenAllachie Sherry"));
    alcohols.persistAlcohol(
        Alcohol.builder().korName("글렌알라키 8년 셰리").engName("GlenAllachie 8yo Sherry").age("8"));
    reader.willSucceed(GLEN);
    decision.willReturn(
        new DecisionResult.Success(
            "model",
            Map.of(
                "candidate_pick",
                new DecisionAnswer.Choice("B", Map.of("A", 0.15, "B", 0.75, "NONE", 0.10), 0.9)),
            new DecisionUsage(40, 2)));
    try (var client = HttpClient.newHttpClient()) {
      var response = client.send(streamRequest(photo), HttpResponse.BodyHandlers.ofString());
      assertThat(response.body())
          .containsOnlyOnce("event:completed")
          .doesNotContain("llmCalls", "instructions", "probabilities");
      var result = mapper.readTree(response.body().split("event:completed\\ndata:")[1]);
      var candidates = result.get("candidates");
      assertThat(candidates).hasSize(2);
      assertThat(decision.requests()).hasSize(1);
      assertThat(candidates.at("/0/decisionScore").doubleValue()).isEqualTo(0.75);
      assertThat(candidates.at("/1/decisionScore").doubleValue()).isEqualTo(0.15);
      long id = result.get("analysisId").asLong();
      var detailCandidates = body(detail(id, bearer)).at("/data/candidates");
      assertThat(detailCandidates).hasSize(2);
      for (int i = 0; i < candidates.size(); i++) {
        var legacy = detailCandidates.get(i);
        assertThat(legacy.has("decisionScore")).isFalse();
        assertThat(legacy.get("alcoholId")).isEqualTo(candidates.get(i).get("alcoholId"));
      }
      assertThat(remaining()).isEqualTo(9);

      var original = body(upload(photo)).at("/data/candidates");
      assertThat(original).hasSize(2);
      assertThat(original).allMatch(item -> !item.has("decisionScore"));
      assertThat(remaining()).isEqualTo(8);

      decision.clear();
      var fallback = client.send(streamRequest(photo), HttpResponse.BodyHandlers.ofString());
      var unranked = mapper.readTree(fallback.body().split("event:completed\ndata:")[1]);
      assertThat(unranked.get("candidates"))
          .hasSize(2)
          .allMatch(item -> item.path("decisionScore").isNull());
      assertThat(remaining()).isEqualTo(7);
    }
  }

  @Test
  @DisplayName("서블릿이 파일을 거절해도 413과 미차감 안내를 반환한다")
  void multipart_한도를_넘으면_미차감한다() throws Exception {
    var payload =
        HttpRequest.BodyPublishers.concat(
            HttpRequest.BodyPublishers.ofString(
                "--photoBoundary\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"test.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n"),
            HttpRequest.BodyPublishers.ofByteArray(new byte[5 * 1024 * 1024 + 1024]),
            HttpRequest.BodyPublishers.ofString("\r\n--photoBoundary--\r\n"));
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + ANALYSES))
            .header("Authorization", bearer)
            .header("Content-Type", "multipart/form-data; boundary=photoBoundary")
            .POST(payload)
            .build();
    var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(413);
    var json = mapper.readTree(response.body());
    assertThat(json.at("/errors/0/code").asText()).isEqualTo("PHOTO_TOO_LARGE");
    assertThat(json.at("/meta/charged").asText()).isEqualTo("false");
    assertThat(remaining()).isEqualTo(10);
    assertThat(reader.callCount()).isZero();
  }

  @Test
  @DisplayName("마지막 사진이 예약 중이면 소진으로 안내하지 않고 반납 뒤 다시 허용한다")
  void 마지막_예약을_기다린다() throws Exception {
    long userId = getTokenUserId();
    for (int i = 0; i < 9; i++) {
      var used = admission.reserve(userId);
      admission.charge(used);
      admission.release(used);
    }
    var pending = admission.reserve(userId);
    try {
      error(upload(photo), 429, "ANALYSIS_PENDING", false);
      assertThat(remaining()).isZero();
    } finally {
      admission.release(pending);
    }
    assertThat(remaining()).isOne();
    assertThat(reader.callCount()).isZero();
  }

  @Test
  @DisplayName("라벨과 확정 제품을 표시하고 상세 조회는 본인 사진만 5분간 제공한다")
  void 확정_결과를_다시_읽는다() throws Exception {
    var alcohol = glen();
    reader.willSucceed(GLEN);
    var first = body(upload(photo)).path("data");
    assertThat(first.path("outcome").asText()).isEqualTo("MATCHED");
    assertThat(first.at("/alcohol/alcoholId").asLong()).isEqualTo(alcohol.getId());
    assertThat(first.at("/alcohol/imageUrl").asText()).isEqualTo(alcohol.getImageUrl());
    assertThat(first.at("/alcohol/age").asText()).isEqualTo("8");
    assertThat(first.at("/label/age").asInt()).isEqualTo(8);
    assertThat(first.at("/label/visibleText").asText()).isEqualTo("AGED 8 YEARS");
    assertThat(first.at("/quota/remaining").asInt()).isEqualTo(9);
    long id = first.path("analysisId").asLong();
    var response = detail(id, bearer);
    response.assertThat().hasStatusOk();
    assertThat(response.getResponse().getHeader("Cache-Control")).contains("no-store");
    var data = body(response).path("data");
    assertThat(data.path("alcohol")).isEqualTo(first.path("alcohol"));
    assertThat(data.path("label")).isEqualTo(first.path("label"));
    assertThat(data.path("registrationAvailable").booleanValue()).isFalse();
    verifyPhoto(id, data.path("photoUrl").asText());
    assertThat(data.has("llmCalls") || data.has("stages") || data.has("photoObjectKey")).isFalse();
    assertFailure(register(id, bearer), 400, "REGISTRATION_NOT_ALLOWED");
    assertThat(registrations.findByAnalysisId(id)).isEmpty();
    assertThat(remaining()).isEqualTo(9);
    assertThat(reader.callCount()).isOne();
  }

  private void verifyPhoto(long id, String url) throws Exception {
    String key = analyses.findById(id).orElseThrow().getPhotoObjectKey();
    byte[] bytes = storage.find(key).orElseThrow();
    String bucket = TestContainersConfig.getTestBucket();
    minio.putObject(
        put -> put.bucket(bucket).key(key).contentType("image/jpeg"), RequestBody.fromBytes(bytes));
    try {
      URI uri = URI.create(url);
      assertThat(uri.getRawQuery().contains("X-Amz-Expires=300")).isTrue();
      var response =
          HttpClient.newHttpClient()
              .send(
                  HttpRequest.newBuilder(uri).GET().build(),
                  HttpResponse.BodyHandlers.ofByteArray());
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).isEqualTo(bytes);
      assertThat(response.headers().firstValue("Cache-Control")).hasValue("private, no-store");
    } finally {
      minio.deleteObject(del -> del.bucket(bucket).key(key));
    }
  }

  @Test
  @DisplayName("후보 순서를 유지하고 사용자가 후보를 고르지 않으면 추가 요청을 받는다")
  void 후보에서_추가를_요청한다() throws Exception {
    var lower =
        alcohols.persistAlcohol(
            Alcohol.builder()
                .korName("글렌알라키 셰리")
                .engName("GlenAllachie Sherry")
                .imageUrl("https://example.com/sherry.jpg"));
    var higher =
        alcohols.persistAlcohol(
            Alcohol.builder()
                .korName("글렌알라키 8년 셰리")
                .engName("GlenAllachie 8yo Sherry")
                .age("8")
                .imageUrl("https://example.com/sherry8.jpg"));
    reader.willSucceed(GLEN);
    var first = body(upload(photo)).path("data");
    assertThat(first.path("outcome").asText()).isEqualTo("CANDIDATES");
    assertThat(first.path("registrationAvailable").asBoolean()).isTrue();
    long id = first.path("analysisId").asLong();
    var ids = analyses.findById(id).orElseThrow().getCandidateAlcoholIds();
    assertThat(ids).containsExactly(higher.getId(), lower.getId());
    for (int i = 0; i < 2; i++) {
      var candidate = first.path("candidates").get(i);
      assertThat(candidate.path("alcoholId").asLong()).isEqualTo(ids.get(i));
      var expected = i == 0 ? higher : lower;
      assertThat(candidate.path("imageUrl").asText()).isEqualTo(expected.getImageUrl());
      assertThat(candidate.path("age").asText(null)).isEqualTo(expected.getAge());
    }
    assertThat(body(detail(id, bearer)).at("/data/candidates")).isEqualTo(first.path("candidates"));
    register(id, bearer).assertThat().hasStatusOk();
    assertThat(remaining()).isEqualTo(9);
  }

  @Test
  @DisplayName("같은 미등록 분석에 6건이 동시에 요청해도 한 번만 접수하고 재시도에 같은 번호를 반환한다")
  void 동시_접수와_재시도는_멱등하다() throws Exception {
    long id = noMatch();
    var start = new CountDownLatch(1);
    var ready = new CountDownLatch(6);
    var results = new ArrayList<Future<Long>>();
    try (var pool = Executors.newFixedThreadPool(6)) {
      for (int i = 0; i < 6; i++) {
        results.add(
            pool.submit(
                () -> {
                  ready.countDown();
                  if (!start.await(10, TimeUnit.SECONDS)) throw new AssertionError("시작 신호 시간 초과");
                  var response = register(id, bearer);
                  response.assertThat().hasStatusOk();
                  return body(response).at("/data/registrationId").longValue();
                }));
      }
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      long registrationId = results.getFirst().get(15, TimeUnit.SECONDS);
      assertThat(registrationId).isPositive();
      for (var result : results)
        assertThat(result.get(15, TimeUnit.SECONDS)).isEqualTo(registrationId);
      assertThat(body(register(id, bearer)).at("/data/registrationId").asLong())
          .isEqualTo(registrationId);
    }
    var stored = registrations.findByAnalysisId(id).orElseThrow();
    assertThat(stored.getCreatePrincipal().getId()).isEqualTo(getTokenUserId());
    assertThat(stored.getPhotoObjectKey())
        .isEqualTo(analyses.findById(id).orElseThrow().getPhotoObjectKey());
    var data = body(detail(id, bearer)).path("data");
    assertThat(data.path("registrationRequested").asBoolean()).isTrue();
    assertThat(data.path("registrationAvailable").asBoolean(true)).isFalse();
    assertThat(reader.callCount()).isOne();
    assertThat(decision.requests()).hasSize(1);
    assertThat(remaining()).isEqualTo(9);
  }

  @Test
  @DisplayName("관리자와 사용자가 같은 분석을 동시에 접수하면 같은 요청 ID를 받는다")
  void 관리자와_사용자의_동시_접수도_멱등하다() throws Exception {
    long id = noMatch();
    long userId = getTokenUserId();
    var start = new CyclicBarrier(2);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var admin =
          pool.submit(
              () -> {
                start.await(10, TimeUnit.SECONDS);
                return registrationService.request(id).id();
              });
      var user =
          pool.submit(
              () -> {
                start.await(10, TimeUnit.SECONDS);
                return registrationService.requestForUser(userId, id);
              });
      var storedId = admin.get(15, TimeUnit.SECONDS);
      assertThat(user.get(15, TimeUnit.SECONDS)).isEqualTo(storedId);
      assertThat(registrations.findByAnalysisId(id).orElseThrow().getId()).isEqualTo(storedId);
    }
    assertThat(remaining()).isEqualTo(9);
  }

  @Test
  @DisplayName("타인, 같은 번호의 관리자, 삭제한 분석은 이미 요청이 있어도 404로 응답한다")
  void 소유자가_아니면_분석과_접수를_숨긴다() throws Exception {
    long id = noMatch();
    String other = "Bearer " + authSupport.getRandomAccessToken();
    inaccessible(id, other);
    assertThat(registrations.findByAnalysisId(id)).isEmpty();
    register(id, bearer).assertThat().hasStatusOk();
    inaccessible(id, other);
    jdbc.update("update vision_analyses set create_principal_type = 'ADMIN' where id = ?", id);
    inaccessible(id, bearer);
    jdbc.update("delete from vision_analyses where id = ?", id);
    inaccessible(id, bearer);
    assertThat(registrations.findByAnalysisId(id)).isPresent();
  }

  @Test
  @DisplayName("잘못된 분석 번호는 한도 차감 없이 입력 오류로 응답한다")
  void 잘못된_번호를_거절한다() throws Exception {
    assertFailure(
        mockMvcTester.get().uri(ANALYSES + "/invalid").header("Authorization", bearer).exchange(),
        400,
        "ANALYSIS_ID_INVALID");
    assertFailure(register(0, bearer), 400, "ANALYSIS_ID_INVALID");
    assertFailure(
        mockMvcTester
            .post()
            .uri(REGISTRATIONS)
            .header("Authorization", bearer)
            .contentType(MediaType.TEXT_PLAIN)
            .content("test")
            .exchange(),
        415,
        "UNSUPPORTED_CONTENT_TYPE");
    assertFailure(
        mockMvcTester
            .post()
            .uri(REGISTRATIONS)
            .header("Authorization", bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}")
            .exchange(),
        400,
        "ANALYSIS_ID_INVALID");
    assertThat(remaining()).isEqualTo(10);
  }

  @Test
  @DisplayName("실패로 저장한 분석은 상세와 등록에서 모두 숨긴다")
  void 실패_기록을_숨긴다() throws Exception {
    reader.willFail(ImageReadingFailureType.TIMEOUT);
    error(upload(photo), 503, "LABEL_READER_UNAVAILABLE", true);
    long id =
        jdbc.queryForObject(
            "select id from vision_analyses where outcome = 'FAILED' and create_principal_id = ? order by id desc limit 1",
            Long.class,
            getTokenUserId());
    inaccessible(id, bearer);
    assertThat(remaining()).isEqualTo(9);
  }

  private void inaccessible(long id, String token) throws Exception {
    assertFailure(detail(id, token), 404, "ANALYSIS_NOT_FOUND");
    assertFailure(register(id, token), 404, "ANALYSIS_NOT_FOUND");
  }

  private void assertFailure(MvcTestResult result, int status, String code) throws Exception {
    result.assertThat().hasStatus(status);
    var json = body(result);
    assertThat(json.at("/errors/0/code").asText()).isEqualTo(code);
    assertThat(json.at("/meta/charged").isMissingNode()).isTrue();
    assertThat(json.path("data").isEmpty()).isTrue();
  }

  private Alcohol glen() {
    return alcohols.persistAlcohol(
        Alcohol.builder()
            .korName("글렌알라키 8년")
            .engName("GlenAllachie 8yo")
            .age("8")
            .imageUrl("https://example.com/glen.jpg"));
  }

  private long noMatch() throws Exception {
    reader.willSucceed(LABEL);
    var data = body(upload(photo)).path("data");
    assertThat(data.path("outcome").asText()).isEqualTo("NO_MATCH");
    assertThat(data.path("registrationAvailable").asBoolean()).isTrue();
    return data.path("analysisId").asLong();
  }

  private MvcTestResult detail(long id, String token) {
    return mockMvcTester.get().uri(ANALYSES + "/" + id).header("Authorization", token).exchange();
  }

  private MvcTestResult register(long id, String token) {
    return mockMvcTester
        .post()
        .uri(REGISTRATIONS)
        .header("Authorization", token)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"analysisId\":" + id + "}")
        .exchange();
  }

  private MvcTestResult upload(byte[] bytes) {
    return mockMvcTester
        .post()
        .uri(ANALYSES)
        .header("Authorization", bearer)
        .multipart()
        .file("photo", bytes)
        .exchange();
  }

  private int remaining() throws Exception {
    var response = mockMvcTester.get().uri(QUOTA).header("Authorization", bearer).exchange();
    response.assertThat().hasStatusOk();
    return body(response).at("/data/remaining").asInt(-1);
  }

  private void error(MvcTestResult result, int status, String code, boolean charged)
      throws Exception {
    result.assertThat().hasStatus(status);
    var json = body(result);
    assertThat(json.at("/errors/0/code").asText()).isEqualTo(code);
    assertThat(json.at("/errors/0/message").asText()).isNotBlank();
    assertThat(json.at("/meta/charged").booleanValue()).isEqualTo(charged);
    assertThat(json.at("/meta/charged").isBoolean()).isTrue();
  }

  private JsonNode body(MvcTestResult result) throws Exception {
    return mapper.readTree(result.getResponse().getContentAsByteArray());
  }
}
