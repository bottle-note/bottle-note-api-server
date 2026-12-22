package app.bottlenote.vision.product.controller.docs;

import static app.bottlenote.vision.exception.VisionExceptionCode.*;

import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.product.controller.UserVisionErrors;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

@Component
public class UserVisionErrorDocs implements OperationCustomizer {
  @Override
  public Operation customize(Operation operation, HandlerMethod handler) {
    if (handler.hasMethodAnnotation(UserVisionApiDocs.Quota.class)) {
      describe(operation, "잔여 횟수를 확인할 수 없습니다. 잠시 후 조회만 다시 시도하세요.", ANALYSIS_QUOTA_UNAVAILABLE);
    } else if (handler.hasMethodAnnotation(UserVisionApiDocs.Analyze.class)) {
      describe(
          operation,
          "사진이 없거나 비었거나 multipart가 아니면 PHOTO_REQUIRED, 파일이 여러 개면 PHOTO_SINGLE_REQUIRED입니다. photo 한 장만 전송하세요.",
          PHOTO_REQUIRED,
          PHOTO_SINGLE_REQUIRED);
      describe(
          operation,
          "PHOTO_TOO_LARGE는 파일 용량을 줄이세요. PHOTO_RESOLUTION_EXCEEDED는 긴 변과 총 픽셀 수를 줄이세요.",
          PHOTO_TOO_LARGE,
          PHOTO_RESOLUTION_EXCEEDED);
      describe(operation, "파일 내용이 지원 형식과 다릅니다. 확장자만 바꾸지 말고 JPEG로 변환하세요.", PHOTO_UNSUPPORTED_FORMAT);
      describe(operation, "파일을 디코딩하지 못했습니다. 손상되지 않은 다른 사진을 선택하세요.", PHOTO_DECODE_FAILED);
      describe(
          operation,
          "DAILY_ANALYSIS_LIMIT_EXCEEDED는 한국 시간 다음 자정까지 분석을 중지하세요. ANALYSIS_PENDING은 진행 중인 요청이 끝난 뒤 잔여량을 조회하세요. ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED는 잠시 뒤 재시도할 수 있습니다.",
          DAILY_ANALYSIS_LIMIT_EXCEEDED,
          ANALYSIS_PENDING,
          ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED);
      describe(
          operation,
          "판독 요청을 거절했거나 판독 결과를 해석하지 못했습니다. 사진을 확인하고 차감 여부를 함께 표시하세요.",
          LABEL_READER_REJECTED,
          LABEL_OUTPUT_INVALID);
      describe(
          operation,
          "판독 설정·통신 장애, 사진 저장 실패, 한도 확인 실패를 구분하세요. 사용량을 확인할 수 없으면 횟수를 추측하지 마세요.",
          LABEL_READER_NOT_CONFIGURED,
          LABEL_READER_UNAVAILABLE,
          PHOTO_STORAGE_FAILED,
          ANALYSIS_QUOTA_UNAVAILABLE);
      describe(
          operation,
          "분석 기록 저장에 실패했습니다. 기타 서버 오류로 meta.charged가 없으면 잔여량을 다시 조회하세요.",
          ANALYSIS_RECORD_FAILED);
    }
    return operation;
  }

  private static void describe(
      Operation operation, String description, VisionExceptionCode... codes) {
    MediaType json =
        new MediaType().schema(new Schema<>().$ref("#/components/schemas/ErrorResponse"));
    StringBuilder details = new StringBuilder(description);
    for (var code : codes) {
      details
          .append("\n\n")
          .append(code.name())
          .append(" · ")
          .append(UserVisionErrors.message(code));
      switch (code) {
        case ANALYSIS_QUOTA_UNAVAILABLE -> example(json, code, null);
        case LABEL_READER_NOT_CONFIGURED,
            LABEL_READER_REJECTED,
            PHOTO_STORAGE_FAILED,
            ANALYSIS_RECORD_FAILED -> {
          example(json, code, false);
          example(json, code, true);
        }
        case LABEL_READER_UNAVAILABLE, LABEL_OUTPUT_INVALID -> example(json, code, true);
        default -> example(json, code, false);
      }
    }
    operation
        .getResponses()
        .addApiResponse(
            String.valueOf(codes[0].getHttpStatus().value()),
            new ApiResponse()
                .description(details.toString())
                .content(new Content().addMediaType("application/json", json)));
  }

  private static void example(MediaType json, VisionExceptionCode code, Boolean charged) {
    var body = UserVisionErrors.response(code, charged).getBody();
    body.getMeta().put("serverResponseTime", "2026-12-22T10:00:00");
    String suffix = charged == null ? "" : charged ? "_CHARGED" : "_NOT_CHARGED";
    String label = charged == null ? "차감 여부 확인 필요" : charged ? "1장 차감" : "차감 없음";
    json.addExamples(
        code.name() + suffix, new Example().summary(code.name() + " · " + label).value(body));
  }
}
