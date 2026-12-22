package app.bottlenote.vision.product.controller.docs;

import app.bottlenote.vision.product.dto.response.UserVisionAnalysisResponse;
import app.bottlenote.vision.product.dto.response.VisionQuotaResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.SchemaProperty;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

public final class UserVisionApiDocs {
  private UserVisionApiDocs() {}

  @Target(ElementType.TYPE)
  @Retention(RetentionPolicy.RUNTIME)
  @Tag(name = "위스키")
  public @interface ApiTag {}

  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  @Operation(
      summary = "오늘 남은 라벨 분석 횟수를 조회한다",
      description =
          """
      로그인한 본인의 사용량입니다. 조회는 횟수를 차감하지 않습니다. 한국 시간으로 매일 00시에 10장으로 초기화합니다.

      화면을 열 때와 사진 분석을 마친 뒤에 조회하세요. 동시에 여러 기기에서 사용할 수 있어 조회가 다음 요청을 보장하지 않습니다.
      remaining이 0이고 pending이 남아 있으면 처리 중이라고 표시하세요. used가 10일 때만 resetsAt 이후에 다시 시도하도록 안내하세요.
      서버가 응답하지 않으면 남은 횟수를 0으로 표시하지 마세요.
      """,
      responses =
          @ApiResponse(
              responseCode = "200",
              description = "현재 사용량과 다음 초기화 시각",
              content = @Content(schema = @Schema(implementation = VisionQuotaResponse.class))))
  public @interface Quota {}

  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  @io.swagger.v3.oas.annotations.parameters.RequestBody(
      required = true,
      content =
          @Content(
              mediaType = "multipart/form-data",
              schemaProperties =
                  @SchemaProperty(
                      name = "photo",
                      schema =
                          @Schema(
                              type = "string",
                              format = "binary",
                              description = "JPEG 또는 HEIC·HEIF 사진 한 장")),
              schema = @Schema(type = "object", requiredProperties = "photo")))
  @Operation(
      summary = "사진 한 장에서 라벨을 읽고 주류를 찾는다",
      description =
          """
      로그인한 사용자만 요청할 수 있습니다. photo에 파일 한 개만 넣으세요. JPEG, HEIC, HEIF를 받습니다.
      파일은 4 MiB(4,194,304바이트) 이하, 긴 변은 10,000px 이하, 전체는 50,000,000픽셀 이하여야 합니다.
      서버는 분석용으로 변환한 사진과 분석 기록을 저장합니다.

      ## 분석이 끝났을 때

      HTTP 200이면 모두 한 장을 사용했습니다. 캐시로 완료한 경우도 같습니다. data.outcome으로 화면을 결정하세요.

      | outcome | 화면에 표시할 내용 |
      | --- | --- |
      | MATCHED | alcohol.alcoholId로 주류 상세를 엽니다. |
      | CANDIDATES | candidates 순서를 유지하고 사용자가 선택하게 합니다. 첫 후보를 자동 확정하지 마세요. |
      | NO_MATCH | 일치하는 주류를 찾지 못했어요. 이름으로 검색해 보세요. |
      | NOT_BOTTLE | 술병을 찾지 못했어요. 병과 라벨이 보이게 찍어 주세요. |
      | UNREADABLE | 라벨을 읽지 못했어요. 빛 반사를 피하고 글자에 초점을 맞춰 주세요. |

      ## 오류와 재시도

      HTTP 상태와 errors[0].code로 분기하세요. 최상위 code는 HTTP 상태 숫자입니다. errors[0].message는 안내 문구입니다.
      401이면 로그인을 안내하고 403 EXPIRED_TOKEN이면 토큰을 갱신하세요. 인증 실패 시 분석은 시작되지 않습니다.
      429는 아래 세 가지 예시를 구분하세요. 서버 혼잡과 예약 대기에는 내일 다시 시도하라는 안내를 표시하지 마세요.

      meta.charged가 true이면 ‘분석 횟수에서 1장이 차감됐어요.’, false이면 ‘분석 횟수는 차감되지 않았어요.’를 덧붙일 수 있습니다.
      한국 시간 자정이 지나도 요청을 접수한 날짜에서 차감합니다. 사진 판정, 라벨 판독, 후보 정렬 중 하나라도 전송을 시도하면 실패해도 한 장을 씁니다. 여러 모델을 호출해도 한 장만 씁니다.
      meta.charged가 없거나 응답이 끊기면 차감 여부를 단정하지 말고 GET /api/v1/vision/quota로 남은 횟수를 확인하세요.
      같은 사진을 다시 보내도 새 요청입니다. 전송 중에는 버튼을 잠그고 5xx나 타임아웃에 자동으로 재전송하지 마세요.
      """,
      responses =
          @ApiResponse(
              responseCode = "200",
              description = "분석 완료. 미인식도 포함합니다.",
              content =
                  @Content(schema = @Schema(implementation = UserVisionAnalysisResponse.class))))
  public @interface Analyze {}
}
