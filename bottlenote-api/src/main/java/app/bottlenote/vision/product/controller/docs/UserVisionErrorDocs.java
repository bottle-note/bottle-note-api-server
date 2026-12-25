package app.bottlenote.vision.product.controller.docs;

import static app.bottlenote.global.exception.custom.code.ValidExceptionCode.JWT_TOKEN_EXCEPTION;
import static app.bottlenote.global.exception.custom.code.ValidExceptionCode.UNKNOWN_ERROR;
import static app.bottlenote.global.exception.custom.code.ValidExceptionCode.UNSUPPORTED_CONTENT_TYPE;
import static app.bottlenote.global.security.jwt.JwtExceptionType.*;
import static app.bottlenote.vision.exception.VisionExceptionCode.*;

import app.bottlenote.global.data.response.Error;
import app.bottlenote.global.data.response.GlobalResponse;
import app.bottlenote.global.exception.custom.code.ExceptionCode;
import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.product.controller.UserVisionErrors;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

@Component
@RequiredArgsConstructor
public class UserVisionErrorDocs implements OperationCustomizer, OpenApiCustomizer {
  private static final String ANALYSIS_ERROR_SCHEMA = "UserVisionAnalysisErrorResponse";
  private static final String ERROR_SCHEMA = "ErrorResponse";

  private final ObjectMapper objectMapper;

  @Override
  public void customise(OpenAPI openApi) {
    nullableAnalysisFields(openApi.getComponents().getSchemas().get("UserVisionAnalysisResponse"));
    openApi
        .getComponents()
        .addSchemas(
            ANALYSIS_ERROR_SCHEMA,
            new ObjectSchema()
                .addProperty("success", new BooleanSchema().example(false))
                .addProperty("code", new IntegerSchema().description("HTTP 상태 코드"))
                .addProperty("data", new ArraySchema().items(new ObjectSchema()).maxItems(0))
                .addProperty(
                    "errors",
                    new ArraySchema().items(new Schema<>().$ref("#/components/schemas/Error")))
                .addProperty(
                    "meta",
                    new ObjectSchema()
                        .additionalProperties(true)
                        .addProperty(
                            "charged",
                            new BooleanSchema()
                                .description(
                                    "true는 1장 차감, false는 미차감입니다. 차감 여부를 반환하지 못하면 필드를 생략합니다."))));
  }

  static void nullableAnalysisFields(Schema<?> result) {
    if (result == null) return;
    nullableReference(result.getProperties().get("label"));
    nullableReference(result.getProperties().get("alcohol"));
  }

  // OpenAPI 3.1에서 참조 타입과 null을 함께 허용한다.
  private static void nullableReference(Schema<?> field) {
    if (field == null || field.get$ref() == null) return;
    field.addAnyOfItem(new Schema<>().$ref(field.get$ref()));
    var empty = new Schema<>();
    empty.addType("null");
    field.addAnyOfItem(empty);
    field.set$ref(null);
  }

  @Override
  public Operation customize(Operation operation, HandlerMethod handler) {
    boolean register = handler.hasMethodAnnotation(UserVisionApiDocs.Register.class);
    if (register || handler.hasMethodAnnotation(UserVisionApiDocs.Detail.class)) {
      describeAuthentication(operation);
      MediaType invalid = json(ERROR_SCHEMA);
      commonExample(
          invalid, ANALYSIS_ID_INVALID, UserVisionErrors.message(ANALYSIS_ID_INVALID), "분석 ID 확인");
      if (register) {
        MediaType unsupported = json(ERROR_SCHEMA);
        commonExample(
            unsupported,
            UNSUPPORTED_CONTENT_TYPE,
            UNSUPPORTED_CONTENT_TYPE.getMessage(),
            "JSON으로 전송");
        addResponse(operation, 415, "Content-Type을 application/json으로 설정하세요.", unsupported);
        commonExample(
            invalid,
            REGISTRATION_NOT_ALLOWED,
            UserVisionErrors.message(REGISTRATION_NOT_ALLOWED),
            "추가 요청 불가");
      }
      addResponse(
          operation,
          400,
          register ? "ID를 확인하세요. REGISTRATION_NOT_ALLOWED이면 추가 요청 버튼을 숨기세요." : "분석 ID 형식을 확인하세요.",
          invalid);
      MediaType missing = json(ERROR_SCHEMA);
      commonExample(
          missing, ANALYSIS_NOT_FOUND, UserVisionErrors.message(ANALYSIS_NOT_FOUND), "결과 닫기");
      addResponse(operation, 404, "존재하지 않거나 본인이 볼 수 없는 분석입니다. 사진을 자동으로 다시 보내지 마세요.", missing);
      MediaType serverError = json(ERROR_SCHEMA);
      commonExample(serverError, UNKNOWN_ERROR, "서버 내부 오류가 발생했습니다.", "같은 ID로 재시도");
      addResponse(operation, 500, "잠시 뒤 같은 ID로 재시도하세요. 분석 횟수는 차감되지 않습니다.", serverError);
    } else if (handler.hasMethodAnnotation(UserVisionApiDocs.Quota.class)) {
      describeAuthentication(operation);
      MediaType quotaUnavailable = json(ERROR_SCHEMA);
      example(quotaUnavailable, ANALYSIS_QUOTA_UNAVAILABLE, null);
      addResponse(operation, 503, "잔여 횟수를 확인할 수 없습니다. 잠시 후 조회만 다시 시도하세요.", quotaUnavailable);
      MediaType serverError = json(ERROR_SCHEMA);
      unknownError(serverError);
      addResponse(operation, 500, "서버 오류로 잔여 횟수를 확인할 수 없습니다. 잠시 후 조회만 다시 시도하세요.", serverError);
    } else if (handler.hasMethodAnnotation(UserVisionStreamDocs.Analyze.class)) {
      describeAuthentication(operation);
      describe(operation, "photo에 사진 한 장만 전송하세요.", PHOTO_REQUIRED, PHOTO_SINGLE_REQUIRED);
      describe(operation, "업로드 용량을 줄이세요.", PHOTO_TOO_LARGE);
      MediaType serverError = json(ANALYSIS_ERROR_SCHEMA);
      unknownError(serverError);
      addResponse(operation, 500, "사진 전송을 자동으로 재시도하지 마세요.", serverError);
    } else if (handler.hasMethodAnnotation(UserVisionApiDocs.Analyze.class)) {
      describeAuthentication(operation);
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
          "분석 기록 저장 실패와 처리하지 못한 서버 오류입니다. meta.charged가 없으면 차감 여부는 알 수 없습니다. 잔여량을 조회하고 사진을 자동으로 재전송하지 마세요.",
          ANALYSIS_RECORD_FAILED);
    }
    return operation;
  }

  private void describe(Operation operation, String description, VisionExceptionCode... codes) {
    MediaType json = json(ANALYSIS_ERROR_SCHEMA);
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
    int status = codes[0].getHttpStatus().value();
    if (status == 500) {
      unknownError(json);
    }
    addResponse(operation, status, details.toString(), json);
  }

  private void describeAuthentication(Operation operation) {
    MediaType unauthorized = json(ERROR_SCHEMA);
    for (var code :
        new ExceptionCode[] {
          JWT_TOKEN_EXCEPTION,
          MALFORMED_TOKEN,
          INVALID_SIGNATURE,
          UNSUPPORTED_TOKEN,
          ILLEGAL_ARGUMENT
        }) {
      commonExample(unauthorized, code, code.getMessage(), "로그인 필요");
    }
    addResponse(operation, 401, "액세스 토큰이 없거나 유효하지 않습니다. 로그인이 필요합니다.", unauthorized);
    MediaType forbidden = json(ERROR_SCHEMA);
    commonExample(forbidden, EXPIRED_TOKEN, EXPIRED_TOKEN.getMessage(), "토큰 갱신 필요");
    addResponse(operation, 403, "EXPIRED_TOKEN이면 액세스 토큰을 갱신하세요.", forbidden);
  }

  private static MediaType json(String schema) {
    return new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + schema));
  }

  private static void addResponse(
      Operation operation, int status, String description, MediaType json) {
    operation
        .getResponses()
        .addApiResponse(
            String.valueOf(status),
            new ApiResponse()
                .description(description)
                .content(new Content().addMediaType("application/json", json)));
  }

  private void unknownError(MediaType json) {
    commonExample(json, UNKNOWN_ERROR, "서버 내부 오류가 발생했습니다.", "차감 여부 확인 필요");
  }

  private void commonExample(MediaType json, ExceptionCode code, String message, String label) {
    var body = GlobalResponse.error(new Error(code, code.getHttpStatus(), message)).getBody();
    addExample(json, ((Enum<?>) code).name(), ((Enum<?>) code).name(), label, body);
  }

  private void example(MediaType json, VisionExceptionCode code, Boolean charged) {
    var body = UserVisionErrors.response(code, charged).getBody();
    String suffix = charged == null ? "" : charged ? "_CHARGED" : "_NOT_CHARGED";
    String label = charged == null ? "차감 여부 확인 필요" : charged ? "1장 차감" : "차감 없음";
    addExample(json, code.name() + suffix, code.name(), label, body);
  }

  private void addExample(
      MediaType json, String key, String code, String label, GlobalResponse body) {
    body.getMeta().put("serverResponseTime", "2026-12-22T10:00:00");
    JsonNode value = objectMapper.valueToTree(body);
    json.addExamples(key, new Example().summary(code + " · " + label).value(value));
  }
}
