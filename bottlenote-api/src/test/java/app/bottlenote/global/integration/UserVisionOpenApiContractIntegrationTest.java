package app.bottlenote.global.integration;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.product.controller.UserVisionErrors;
import com.fasterxml.jackson.databind.JsonNode;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.io.IOException;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@Tag("integration")
@DisplayName("[integration] Product 라벨 분석 OpenAPI")
class UserVisionOpenApiContractIntegrationTest extends OpenApiSpecTestSupport {
  private static final String ANALYSES = "/api/v1/vision/analyses";
  private static final String QUOTA = "/api/v1/vision/quota";
  private static final String POST = "/paths/~1api~1v1~1vision~1analyses/post";
  private static final String GET = "/paths/~1api~1v1~1vision~1quota/get";
  private static final String ERROR_CONTENT = "/content/application~1json";

  @Value("${security.jwt.secret-key}")
  private String jwtSecret;

  @Test
  @DisplayName("분석 스트림의 인증, 파일, 이벤트, 후보 원점수와 사전 오류를 문서화한다")
  void 스트림_계약을_문서화한다() {
    var spec = fetchSpec();
    var op = spec.at("/paths/~1api~1v1~1vision~1analyses~1stream/post");
    assertThat(op.at("/security/0").has("bearerAuth")).isTrue();
    var request = resolve(spec, op.at("/requestBody/content/multipart~1form-data/schema"));
    assertThat(request.at("/properties/photo/format").asText()).isEqualTo("binary");
    assertThat(request.at("/required/0").asText()).isEqualTo("photo");
    assertThat(op.at("/responses/200/content/text~1event-stream/schema/type").asText())
        .isEqualTo("string");
    assertThat(op.path("description").asText())
        .contains(
            "CHECKING_PHOTO",
            "READING_LABEL",
            "MATCHING",
            "FINALIZING",
            "completed",
            "error",
            "decisionScore",
            "8초",
            "10초",
            "ANALYSIS_TIMEOUT",
            "meta.charged");
    var completed = spec.at("/components/schemas/UserVisionStreamResponse");
    var candidate = resolve(spec, completed.at("/properties/candidates/items"));
    assertThat(candidate.at("/properties/decisionScore/type"))
        .anyMatch(node -> "number".equals(node.asText()))
        .anyMatch(node -> "null".equals(node.asText()));
    var legacy = spec.at("/components/schemas/UserVisionAnalysisResponse");
    assertThat(propertyNamesOf(resolve(spec, legacy.at("/properties/candidates/items"))))
        .containsExactlyInAnyOrder("alcoholId", "korName", "engName", "imageUrl", "age");
    assertVisionExample(op, VisionExceptionCode.PHOTO_REQUIRED, false);
    assertVisionExample(op, VisionExceptionCode.PHOTO_TOO_LARGE, false);
  }

  @Test
  @DisplayName("두 요청에 인증을 요구하고 사진 한 장과 사용자용 결과만 문서화한다")
  void 사용자_계약을_문서화한다() {
    var spec = fetchSpec();
    var post = spec.at(POST);
    var get = spec.at(GET);
    for (var op : List.of(post, get)) {
      assertThat(op.at("/security/0").has("bearerAuth")).isTrue();
    }
    var request = resolve(spec, post.at("/requestBody/content/multipart~1form-data/schema"));
    assertThat(request.at("/properties/photo/format").asText()).isEqualTo("binary");
    assertThat(request.at("/required/0").asText()).isEqualTo("photo");
    String data = "/responses/200/content/application~1json/schema/properties/data";
    assertThat(propertyNamesOf(resolve(spec, post.at(data))))
        .containsExactlyInAnyOrder(
            "analysisId",
            "outcome",
            "alcohol",
            "candidates",
            "label",
            "registrationAvailable",
            "registrationRequested",
            "quota",
            "photoUrl");
    assertThat(propertyNamesOf(resolve(spec, get.at(data))))
        .containsExactlyInAnyOrder("limit", "used", "pending", "remaining", "resetsAt");
    assertThat(post.path("description").asText())
        .contains("errors[0].code", "meta.charged", "NO_MATCH", "UNREADABLE", "NOT_BOTTLE", "재전송");
  }

  @Test
  @DisplayName("본인 상세와 등록 요청은 인증, 입력 오류, 비공개 기록 및 재시도 계약을 제공한다")
  void 상세와_요청을_문서화한다() {
    var spec = fetchSpec();
    var detail = spec.at("/paths/~1api~1v1~1vision~1analyses~1{analysisId}/get");
    var register = spec.at("/paths/~1api~1v1~1vision~1registration-requests/post");
    for (var op : List.of(detail, register)) {
      assertThat(op.at("/security/0").has("bearerAuth")).isTrue();
      assertVisionExample(op, VisionExceptionCode.ANALYSIS_NOT_FOUND, null);
      assertVisionExample(op, VisionExceptionCode.ANALYSIS_ID_INVALID, null);
      assertThat(op.at("/responses/401").isMissingNode()).isFalse();
      assertThat(op.at("/responses/403").isMissingNode()).isFalse();
    }
    assertVisionExample(register, VisionExceptionCode.REGISTRATION_NOT_ALLOWED, null);
    assertEnvelope(
        exampleBody(register, 415, "UNSUPPORTED_CONTENT_TYPE"), 415, "UNSUPPORTED_CONTENT_TYPE");
    var schemas = spec.at("/components/schemas");
    for (String field : List.of("label", "alcohol")) {
      var choices = schemas.at("/UserVisionAnalysisResponse/properties/" + field + "/anyOf");
      assertThat(choices.at("/0/$ref").asText()).startsWith("#/components/schemas/Vision");
      assertThat(choices.at("/1/type").asText()).isEqualTo("null");
    }
    for (String field :
        List.of(
            "VisionLabel/properties/age",
            "VisionAlcohol/properties/imageUrl",
            "VisionAlcohol/properties/age")) {
      assertThat(schemas.at("/" + field + "/type")).anyMatch(node -> "null".equals(node.asText()));
    }
    String data = "/responses/200/content/application~1json/schema/properties/data";
    assertThat(propertyNamesOf(resolve(spec, register.at(data))))
        .containsExactlyInAnyOrder("registrationId", "analysisId");
    assertThat(propertyNamesOf(resolve(spec, detail.at(data))))
        .contains("photoUrl", "registrationRequested", "registrationAvailable");
    assertThat(register.path("description").asText()).contains("CANDIDATES", "NO_MATCH", "재시도");
    assertThat(detail.path("description").asText()).contains("5분", "차감");
  }

  @Test
  @DisplayName("인증 실패 예시는 두 API의 실제 미인증 및 만료 응답과 일치한다")
  void 인증_오류를_문서화한다() throws IOException {
    var spec = fetchSpec();
    String expired =
        Jwts.builder()
            .setExpiration(new Date(1))
            .signWith(
                Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret)), SignatureAlgorithm.HS512)
            .compact();
    for (var op : List.of(spec.at(POST), spec.at(GET))) {
      assertThat(childNamesOf(examples(op, 401)))
          .containsExactlyInAnyOrder(
              "JWT_TOKEN_EXCEPTION",
              "MALFORMED_TOKEN",
              "INVALID_SIGNATURE",
              "UNSUPPORTED_TOKEN",
              "ILLEGAL_ARGUMENT");
      assertThat(childNamesOf(examples(op, 403))).containsExactly("EXPIRED_TOKEN");
    }
    assertAuthentication(
        spec.at(POST),
        401,
        "JWT_TOKEN_EXCEPTION",
        mockMvcTester.post().uri(ANALYSES).multipart().exchange());
    assertAuthentication(
        spec.at(GET), 401, "JWT_TOKEN_EXCEPTION", mockMvcTester.get().uri(QUOTA).exchange());
    assertAuthentication(
        spec.at(GET),
        401,
        "MALFORMED_TOKEN",
        mockMvcTester.get().uri(QUOTA).header("Authorization", "Bearer malformed").exchange());
    assertAuthentication(
        spec.at(POST),
        403,
        "EXPIRED_TOKEN",
        mockMvcTester
            .post()
            .uri(ANALYSES)
            .header("Authorization", "Bearer " + expired)
            .multipart()
            .exchange());
    assertAuthentication(
        spec.at(GET),
        403,
        "EXPIRED_TOKEN",
        mockMvcTester.get().uri(QUOTA).header("Authorization", "Bearer " + expired).exchange());
  }

  @Test
  @DisplayName("분석 오류의 차감 필드는 선택 항목이며 429는 세 오류의 미차감 예시를 제공한다")
  void 요청_거절을_문서화한다() {
    var spec = fetchSpec();
    var post = spec.at(POST);
    for (int status : new int[] {400, 413, 415, 422, 429, 500, 502, 503}) {
      var schema = resolve(spec, post.at("/responses/" + status + ERROR_CONTENT + "/schema"));
      var meta = resolve(spec, schema.at("/properties/meta"));
      assertThat(meta.at("/properties/charged/type").asText()).isEqualTo("boolean");
      assertThat(meta.path("required")).noneMatch(field -> field.asText().equals("charged"));
      assertThat(examples(post, status).size()).isPositive();
    }

    assertThat(childNamesOf(examples(post, 429)))
        .containsExactlyInAnyOrder(
            "DAILY_ANALYSIS_LIMIT_EXCEEDED_NOT_CHARGED",
            "ANALYSIS_PENDING_NOT_CHARGED",
            "ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED_NOT_CHARGED");
    assertVisionExample(post, VisionExceptionCode.PHOTO_REQUIRED, false);
    assertVisionExample(post, VisionExceptionCode.PHOTO_SINGLE_REQUIRED, false);
    assertVisionExample(post, VisionExceptionCode.PHOTO_TOO_LARGE, false);
    assertVisionExample(post, VisionExceptionCode.PHOTO_RESOLUTION_EXCEEDED, false);
    assertVisionExample(post, VisionExceptionCode.PHOTO_UNSUPPORTED_FORMAT, false);
    assertVisionExample(post, VisionExceptionCode.PHOTO_DECODE_FAILED, false);
    assertVisionExample(post, VisionExceptionCode.DAILY_ANALYSIS_LIMIT_EXCEEDED, false);
    assertVisionExample(post, VisionExceptionCode.ANALYSIS_PENDING, false);
    assertVisionExample(post, VisionExceptionCode.ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED, false);
    assertThat(post.at("/responses/429/description").asText())
        .contains("다음 자정", "끝난 뒤 잔여량", "잠시 뒤 재시도");
  }

  @Test
  @DisplayName("서버 오류는 같은 코드의 차감 및 미차감과 필드가 생략된 경우를 구분한다")
  void 서버_오류의_차감_여부를_문서화한다() {
    var spec = fetchSpec();
    var post = spec.at(POST);
    for (var code :
        List.of(
            VisionExceptionCode.LABEL_READER_REJECTED,
            VisionExceptionCode.LABEL_READER_NOT_CONFIGURED,
            VisionExceptionCode.PHOTO_STORAGE_FAILED,
            VisionExceptionCode.ANALYSIS_RECORD_FAILED)) {
      assertVisionExample(post, code, true);
      assertVisionExample(post, code, false);
    }
    assertVisionExample(post, VisionExceptionCode.LABEL_READER_UNAVAILABLE, true);
    assertVisionExample(post, VisionExceptionCode.LABEL_OUTPUT_INVALID, true);
    for (var op : List.of(post, spec.at(GET))) {
      assertVisionExample(op, VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE, null);
      var unknown = exampleBody(op, 500, "UNKNOWN_ERROR");
      assertEnvelope(unknown, 500, "UNKNOWN_ERROR");
      assertThat(unknown.at("/meta/charged").isMissingNode()).isTrue();
    }
  }

  private void assertAuthentication(JsonNode op, int status, String code, MvcTestResult result)
      throws IOException {
    result.assertThat().hasStatus(status);
    var actual = mapper.readTree(result.getResponse().getContentAsByteArray());
    var documented = exampleBody(op, status, code);
    assertEnvelope(documented, status, code);
    assertThat(documented.path("errors")).isEqualTo(actual.path("errors"));
    assertThat(documented.at("/meta/charged").isMissingNode()).isTrue();
    assertThat(actual.at("/meta/charged").isMissingNode()).isTrue();
  }

  private void assertVisionExample(JsonNode op, VisionExceptionCode code, Boolean charged) {
    int status = code.getHttpStatus().value();
    String suffix = charged == null ? "" : charged ? "_CHARGED" : "_NOT_CHARGED";
    var body = exampleBody(op, status, code.name() + suffix);
    assertEnvelope(body, status, code.name());
    assertThat(body.at("/errors/0/status").asText()).isEqualTo(code.getHttpStatus().name());
    assertThat(body.at("/errors/0/message").asText()).isEqualTo(UserVisionErrors.message(code));
    var field = body.at("/meta/charged");
    if (charged == null) {
      assertThat(field.isMissingNode()).isTrue();
    } else {
      assertThat(field.isBoolean()).isTrue();
      assertThat(field.booleanValue()).isEqualTo(charged);
    }
  }

  private void assertEnvelope(JsonNode body, int status, String code) {
    assertThat(body.path("success").isBoolean()).isTrue();
    assertThat(body.path("success").booleanValue()).isFalse();
    assertThat(body.path("code").isIntegralNumber()).isTrue();
    assertThat(body.path("code").intValue()).isEqualTo(status);
    assertThat(body.path("data").isArray()).isTrue();
    assertThat(body.path("data").size()).isZero();
    assertThat(body.at("/errors/0/code").asText()).isEqualTo(code);
  }

  private JsonNode exampleBody(JsonNode op, int status, String key) {
    return examples(op, status).path(key).path("value");
  }

  private JsonNode examples(JsonNode op, int status) {
    return op.at("/responses/" + status + ERROR_CONTENT + "/examples");
  }
}
