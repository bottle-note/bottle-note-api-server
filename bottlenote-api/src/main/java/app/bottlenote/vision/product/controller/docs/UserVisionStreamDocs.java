package app.bottlenote.vision.product.controller.docs;

import app.bottlenote.vision.product.dto.response.UserVisionStreamResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.models.OpenAPI;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocAnnotationsUtils;
import org.springframework.stereotype.Component;

@Component
public class UserVisionStreamDocs implements OpenApiCustomizer {
  // text/event-stream의 본문은 문자열이므로 completed의 JSON 스키마는 별도로 등록한다.
  @Override
  public void customise(OpenAPI openApi) {
    if (!openApi.getPaths().containsKey("/api/v1/vision/analyses/stream")) return;
    var components = openApi.getComponents();
    SpringDocAnnotationsUtils.extractSchema(
        components, UserVisionStreamResponse.class, null, null, openApi.getSpecVersion());
    UserVisionErrorDocs.nullableAnalysisFields(
        components.getSchemas().get("UserVisionStreamResponse"));
  }

  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  @Operation(
      summary = "사진 한 장의 분석 진행 상황과 결과를 SSE로 받는다",
      description =
          """
      로그인 후 multipart/form-data의 photo에 사진 한 장을 넣고 Accept에 text/event-stream을 지정하세요.
      파일 형식, 용량, 횟수 차감은 POST /api/v1/vision/analyses와 같습니다. 각 이벤트의 data는 JSON입니다.
      progress의 stage는 CHECKING_PHOTO(사진 확인), READING_LABEL(판독), MATCHING(검색), FINALIZING(저장) 순입니다.
      캐시를 쓰거나 분석을 일찍 끝내면 일부 단계를 생략합니다. 5초에 전송하는 :keep-alive 주석은 무시하세요.
      서버가 사진을 받아 분석을 요청한 뒤 8초가 지나면 후보 재정렬을 새로 시작하지 않습니다. 이때 기존 검색 순서를 유지하며 점수는 null입니다.
      10초 안에 끝나지 않으면 error 이벤트의 errors[0].code는 ANALYSIS_TIMEOUT, 본문의 code는 504입니다.
      모델 호출 전에는 meta.charged가 false, 전송 후에는 true입니다. 차감 여부를 확인할 수 없으면 필드를 생략합니다.
      completed는 UserVisionStreamResponse입니다. candidates 순서를 유지하세요.
      candidates[].decisionScore는 정렬에 쓴 0~1의 원점수입니다. 점수 합계는 1과 다를 수 있습니다.
      점수가 null이면 강조하지 마세요. 기존 분석 API와 상세 조회에는 점수가 없습니다.
      요청을 거절하면 HTTP 오류와 JSON을 반환합니다. 스트림을 열면 HTTP 200이며 completed 또는 error로 끝납니다.
      error는 기존 분석 오류 본문입니다. code, errors[0].code, meta.charged를 확인하세요.
      종료 이벤트 없이 연결이 닫히면 결과와 차감 여부를 알 수 없습니다. 자동 재전송하지 마세요.
      """,
      responses =
          @ApiResponse(
              responseCode = "200",
              description = "진행 이벤트와 종료 이벤트",
              content =
                  @Content(
                      mediaType = "text/event-stream",
                      schema = @Schema(type = "string"),
                      examples =
                          @ExampleObject(
                              value = "event:progress\ndata:{\"stage\":\"CHECKING_PHOTO\"}\n\n"))))
  public @interface Analyze {}
}
