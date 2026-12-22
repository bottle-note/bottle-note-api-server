package app.bottlenote.vision.integration;

import static app.bottlenote.vision.fixture.VisionTestPhotos.jpeg;
import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.IntegrationTestSupport;
import app.bottlenote.common.constant.AuditPrincipalType;
import app.bottlenote.vision.domain.UserAnalysisAdmission;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.fixture.InMemoryVisionPhotoStorage;
import app.external.decision.dto.response.DecisionFailureType;
import app.external.decision.dto.response.DecisionResult;
import app.external.decision.fixture.FakeDecisionClient;
import app.external.imagereading.dto.response.ImageReadingFailureType;
import app.external.imagereading.fixture.FakeImageReadingClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

// 테스트 프로필은 운영 application.yml의 multipart 한도를 상속하지 않는다.
@TestPropertySource(
    properties = {
      "spring.servlet.multipart.max-file-size=5MB",
      "spring.servlet.multipart.max-request-size=6MB"
    })
@Tag("integration")
@DisplayName("[integration] 사용자 라벨 분석")
class UserVisionIntegrationTest extends IntegrationTestSupport {
  private static final String ANALYSES = "/api/v1/vision/analyses";
  private static final String QUOTA = "/api/v1/vision/quota";
  private static final String LABEL =
      """
      {"bottle":true,"labelLegible":true,"englishName":"QuantumTestMalt","koreanName":"","visibleText":""}
      """;
  @Autowired FakeImageReadingClient reader;
  @Autowired FakeDecisionClient decision;
  @Autowired InMemoryVisionPhotoStorage storage;
  @Autowired VisionAnalysisRepository analyses;
  @Autowired UserAnalysisAdmission admission;
  @Autowired StringRedisTemplate redis;
  private String bearer;
  private final byte[] photo = jpeg(300, 200);

  @TestConfiguration(proxyBeanMethods = false)
  static class Fakes {
    @Bean
    @Primary
    FakeDecisionClient fakeDecisionClient() {
      return new FakeDecisionClient();
    }

    @Bean
    @Primary
    FakeImageReadingClient fakeImageReadingClient() {
      return new FakeImageReadingClient();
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
    reader.clear();
    decision.clear();
    storage.allowStore();
    bearer = "Bearer " + getToken();
  }

  @Test
  @DisplayName("로그인하지 않으면 두 API를 모두 거절하고 분석을 시작하지 않는다")
  void 인증을_요구한다() throws Exception {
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
