package app.bottlenote.vision.product.controller.docs;

import app.bottlenote.vision.product.dto.response.UserVisionAnalysisResponse;
import app.bottlenote.vision.product.dto.response.UserVisionRegistrationResponse;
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
      summary = "내 라벨 분석 결과를 다시 조회한다",
      description =
          """
      로그인한 본인의 완료된 분석만 조회합니다. 실패하거나 삭제된 기록은 조회할 수 없습니다. 모델 호출과 횟수 차감은 없습니다.
      분석 응답의 analysisId로 화면을 복원하세요. photoUrl은 5분간 유효하며 공유하거나 영구 저장하지 마세요.
      만료되면 이 API로 새 URL을 받으세요. 잔여량은 GET /api/v1/vision/quota에서 조회하세요.
      제품 정보는 현재 카탈로그 기준입니다. 삭제된 제품은 후보에서 빠지고 확정 제품은 null이 됩니다. 이때 상세 이동을 숨기고 직접 검색을 안내하세요.
      registrationRequested가 true이면 ‘추가 요청 완료’로 표시하고 요청 버튼을 숨기세요.
      404이면 결과를 닫고 촬영 화면으로 돌아가세요. 사진은 자동으로 다시 전송하지 마세요.
      """,
      responses =
          @ApiResponse(
              responseCode = "200",
              description = "본인 분석 결과와 임시 사진 URL",
              content =
                  @Content(schema = @Schema(implementation = UserVisionAnalysisResponse.class))))
  public @interface Detail {}

  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  @Operation(
      summary = "라벨 분석으로 위스키 추가를 요청한다",
      description =
          """
      로그인한 본인의 CANDIDATES 또는 NO_MATCH 결과에서만 요청할 수 있습니다.
      사용자가 확인하면 JSON으로 analysisId만 보내세요. 저장된 사진과 판독 정보를 사용합니다.
      모델 호출과 횟수 차감은 없습니다. 같은 분석에 동시에 요청해도 같은 registrationId를 반환합니다.
      응답이 끊기면 같은 ID로 접수를 재시도하세요. 삭제된 분석이면 404를 반환합니다. 분석을 다시 요청하지 마세요.
      HTTP 200은 접수 완료입니다. 카탈로그에 위스키가 등록됐다는 의미는 아닙니다.
      """,
      responses =
          @ApiResponse(
              responseCode = "200",
              description = "신규 또는 기존 접수 번호",
              content =
                  @Content(
                      schema = @Schema(implementation = UserVisionRegistrationResponse.class))))
  public @interface Register {}

  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  @Operation(
      summary = "오늘 남은 라벨 분석 횟수를 조회한다",
      description =
          """
      로그인한 본인의 사용량입니다. 조회는 횟수를 차감하지 않습니다. 한국 시간으로 매일 00시에 10장으로 초기화합니다.

      화면을 열 때와 사진 분석을 마친 뒤에 조회하세요. 동시에 여러 기기에서 사용할 수 있어 조회가 다음 요청을 보장하지 않습니다.
      remaining이 0이고 pending이 남아 있으면 처리 중이라고 표시하세요. used가 limit에 도달하면 resetsAt 이후에 다시 시도하도록 안내하세요.
      401이면 로그인하고 403 EXPIRED_TOKEN이면 토큰을 갱신한 뒤 조회하세요.
      5xx 또는 응답이 없으면 사용량을 확인할 수 없다고 표시하고 잠시 뒤 조회만 다시 시도하세요.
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
      | MATCHED | alcohol.imageUrl과 제품명을 보여주고 선택하면 alcohol.alcoholId로 상세를 엽니다. |
      | CANDIDATES | candidates 순서를 유지하고 사용자가 선택하게 합니다. 첫 후보를 자동 확정하지 마세요. |
      | NO_MATCH | 라벨과 숙성 연수를 보여주고 위스키 추가 요청을 안내하세요. |
      | NOT_BOTTLE | 술병을 찾지 못했어요. 병과 라벨이 보이게 찍어 주세요. |
      | UNREADABLE | 라벨을 읽지 못했어요. 빛 반사를 피하고 글자에 초점을 맞춰 주세요. |

      label.name과 label.visibleText는 읽어낸 이름과 문구입니다. label.age가 null이면 연산을 숨기세요.
      후보의 imageUrl과 age는 등록된 제품 정보입니다. 사진이 없으면 기본 이미지를 표시하세요.
      registrationAvailable이 true이면 POST /api/v1/vision/registration-requests로 추가 요청을 보낼 수 있습니다.
      analysisId는 화면 복원에 사용하세요. quota가 없으면 GET /api/v1/vision/quota로 잔여량만 다시 조회하세요.

      ## 오류와 재시도

      HTTP 상태와 errors[0].code로 분기하세요. 최상위 code는 HTTP 상태 숫자입니다.
      401이면 다시 로그인하도록 안내하세요. 403 EXPIRED_TOKEN이면 토큰을 갱신하고, 갱신에 실패하면 다시 로그인하도록 안내하세요.
      두 인증 오류는 분석을 시작하기 전에 반환하며 meta.charged를 생략합니다.

      | 429의 errors[0].code | 화면 안내 |
      | --- | --- |
      | DAILY_ANALYSIS_LIMIT_EXCEEDED | 오늘 할당량을 모두 사용했습니다. resetsAt 또는 한국 시간 다음 자정 이후 다시 시도하도록 안내하세요. |
      | ANALYSIS_PENDING | 진행 중인 요청이 끝나면 잔여량을 조회하고, 남은 횟수가 있으면 다시 시도하도록 안내하세요. |
      | ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED | 서버가 혼잡합니다. 잠시 뒤 다시 시도하도록 안내하세요. |

      meta.charged가 true이면 ‘분석 횟수에서 1장이 차감됐어요.’, false이면 ‘분석 횟수는 차감되지 않았어요.’를 덧붙일 수 있습니다.
      한국 시간 자정이 지나도 요청을 접수한 날짜에서 차감합니다. 사진 판정, 라벨 판독, 후보 정렬 중 하나라도 전송을 시도하면 실패해도 한 장을 씁니다. 여러 모델을 호출해도 한 장만 씁니다.
      UNKNOWN_ERROR이거나 오류 본문을 읽을 수 없으면 화면에 공통 오류 안내를 표시하세요.
      5xx에 meta.charged가 없거나 응답을 받지 못하면 차감 여부는 알 수 없습니다. GET /api/v1/vision/quota로 현재 잔여량을 확인하세요.
      잔여량은 다른 요청과 날짜 변경의 영향도 받으므로 개별 요청의 차감 여부를 뜻하지 않습니다.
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
