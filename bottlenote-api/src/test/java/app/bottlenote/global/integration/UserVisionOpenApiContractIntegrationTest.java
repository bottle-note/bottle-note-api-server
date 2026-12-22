package app.bottlenote.global.integration;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.product.controller.UserVisionErrors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
@DisplayName("[integration] Product 라벨 분석 OpenAPI")
class UserVisionOpenApiContractIntegrationTest extends OpenApiSpecTestSupport {
  @Test
  @DisplayName("두 요청에 인증을 요구하고 사진 한 장과 사용자용 결과만 문서화한다")
  void 사용자_계약을_문서화한다() {
    var spec = fetchSpec();
    var post = spec.at("/paths/~1api~1v1~1vision~1analyses/post");
    var get = spec.at("/paths/~1api~1v1~1vision~1quota/get");
    for (var op : java.util.List.of(post, get)) {
      assertThat(op.at("/security/0").has("bearerAuth")).isTrue();
      assertThat(op.at("/responses/401").isMissingNode()).isFalse();
      assertThat(op.at("/responses/403").isMissingNode()).isFalse();
    }
    var request = resolve(spec, post.at("/requestBody/content/multipart~1form-data/schema"));
    assertThat(request.at("/properties/photo/format").asText()).isEqualTo("binary");
    assertThat(request.at("/required/0").asText()).isEqualTo("photo");
    String data = "/responses/200/content/application~1json/schema/properties/data";
    assertThat(propertyNamesOf(resolve(spec, post.at(data))))
        .containsExactlyInAnyOrder("analysisId", "outcome", "alcohol", "candidates");
    assertThat(propertyNamesOf(resolve(spec, get.at(data))))
        .containsExactlyInAnyOrder("limit", "used", "pending", "remaining", "resetsAt");
    assertThat(post.path("description").asText())
        .contains("errors[0].code", "meta.charged", "NO_MATCH", "UNREADABLE", "NOT_BOTTLE", "재전송");
  }

  @Test
  @DisplayName("오류별 예시는 실제 상태·코드·문구와 일치하고 429 세 경우를 구분한다")
  void 오류별_복구_안내를_제공한다() {
    var responses = fetchSpec().at("/paths/~1api~1v1~1vision~1analyses/post/responses");
    for (int status : new int[] {400, 413, 415, 422, 429, 500, 502, 503}) {
      var json = responses.path(String.valueOf(status)).at("/content/application~1json");
      assertThat(json.at("/schema/$ref").asText()).isEqualTo("#/components/schemas/ErrorResponse");
      assertThat(json.path("examples").size()).isPositive();
      for (var example : json.path("examples")) {
        var body = example.path("value");
        var code = VisionExceptionCode.valueOf(body.at("/errors/0/code").asText());
        assertThat(code.getHttpStatus().value()).isEqualTo(status);
        assertThat(body.at("/errors/0/message").asText()).isEqualTo(UserVisionErrors.message(code));
        if (code != VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE)
          assertThat(body.at("/meta/charged").isBoolean()).isTrue();
      }
    }
    assertThat(responses.at("/429/description").asText())
        .contains(
            "DAILY_ANALYSIS_LIMIT_EXCEEDED",
            "ANALYSIS_PENDING",
            "ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED");
  }
}
