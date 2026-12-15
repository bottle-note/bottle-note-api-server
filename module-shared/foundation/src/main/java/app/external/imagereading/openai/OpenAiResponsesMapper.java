package app.external.imagereading.openai;

import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.imagereading.dto.response.ImageReadingFailureType;
import app.external.imagereading.dto.response.ImageReadingResult;
import app.external.imagereading.dto.response.ImageReadingUsage;
import app.external.imagereading.openai.config.OpenAiImageReadingProperties;
import app.external.imagereading.openai.dto.OpenAiResponsesRequest;
import app.external.imagereading.openai.dto.OpenAiResponsesResponse;
import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;

/**
 * OpenAI Responses API 계약 변환기. 이미지와 지시문을 사용자 메시지 하나로 보내고, 출력 스키마는 Structured Outputs의 json_schema
 * 형식(strict)으로 보낸다.
 *
 * <p>응답은 output의 message 항목에서 output_text를 모으고, refusal이나 incomplete 상태는 실패로 돌려준다.
 */
public class OpenAiResponsesMapper {
  private static final String MESSAGE_TYPE = "message";
  private static final String OUTPUT_TEXT_TYPE = "output_text";
  private static final String REFUSAL_TYPE = "refusal";
  private static final String INCOMPLETE_STATUS = "incomplete";
  private static final String COMPLETED_STATUS = "completed";

  private final ObjectMapper objectMapper;

  public OpenAiResponsesMapper(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public OpenAiResponsesRequest toRequest(
      ImageReadingRequest request, OpenAiImageReadingProperties properties) {
    List<Object> content =
        List.of(
            OpenAiResponsesRequest.InputText.of(request.instructions()),
            OpenAiResponsesRequest.InputImage.of(request.image().toDataUrl()));
    String effort = properties.getReasoningEffort();
    return new OpenAiResponsesRequest(
        properties.getModel(),
        List.of(OpenAiResponsesRequest.Message.user(content)),
        new OpenAiResponsesRequest.Text(
            OpenAiResponsesRequest.Format.jsonSchema(request.schemaName(), request.schema())),
        properties.getMaxOutputTokens(),
        effort == null || effort.isBlank() ? null : new OpenAiResponsesRequest.Reasoning(effort),
        // 판독용 사진을 공급자 쪽에 대화 상태로 남기지 않는다
        false);
  }

  public ImageReadingResult toResult(String body, int httpStatus) {
    OpenAiResponsesResponse response;
    try {
      response = objectMapper.readValue(body, OpenAiResponsesResponse.class);
    } catch (JacksonException e) {
      return failure(
          ImageReadingFailureType.INVALID_RESPONSE,
          httpStatus,
          null,
          "응답 JSON을 해석할 수 없습니다: " + e.getOriginalMessage());
    }
    if (response == null) {
      return failure(ImageReadingFailureType.INVALID_RESPONSE, httpStatus, null, "응답 본문이 비어 있습니다");
    }
    String id = response.id();
    if (INCOMPLETE_STATUS.equals(response.status())) {
      String reason =
          response.incompleteDetails() == null ? "unknown" : response.incompleteDetails().reason();
      return failure(
          ImageReadingFailureType.INCOMPLETE, httpStatus, id, "응답이 완료되지 않았습니다: " + reason);
    }
    if (response.status() != null && !COMPLETED_STATUS.equals(response.status())) {
      return failure(
          ImageReadingFailureType.INVALID_RESPONSE,
          httpStatus,
          id,
          "응답 상태가 completed가 아닙니다: " + response.status());
    }

    StringBuilder text = new StringBuilder();
    for (OpenAiResponsesResponse.OutputItem item : nullToEmpty(response.output())) {
      if (item == null || !MESSAGE_TYPE.equals(item.type())) {
        continue;
      }
      for (OpenAiResponsesResponse.Content content : nullToEmpty(item.content())) {
        if (content == null) {
          continue;
        }
        if (REFUSAL_TYPE.equals(content.type())) {
          return failure(ImageReadingFailureType.REFUSED, httpStatus, id, "모델이 판독을 거부했습니다");
        }
        if (OUTPUT_TEXT_TYPE.equals(content.type()) && content.text() != null) {
          text.append(content.text());
        }
      }
    }
    if (text.isEmpty()) {
      return failure(ImageReadingFailureType.INVALID_RESPONSE, httpStatus, id, "output_text가 없습니다");
    }
    String outputJson = text.toString();
    if (!isJsonObject(outputJson)) {
      return failure(
          ImageReadingFailureType.INVALID_RESPONSE, httpStatus, id, "output_text가 JSON 객체가 아닙니다");
    }
    return new ImageReadingResult.Success(
        id,
        response.model() == null ? "" : response.model(),
        toUsage(response.usage()),
        outputJson);
  }

  private boolean isJsonObject(String value) {
    try {
      JsonNode node = objectMapper.readTree(value);
      return node != null && node.isObject();
    } catch (JacksonException e) {
      return false;
    }
  }

  private ImageReadingUsage toUsage(OpenAiResponsesResponse.Usage usage) {
    if (usage == null) {
      return ImageReadingUsage.empty();
    }
    long input = usage.inputTokens() == null ? 0 : usage.inputTokens();
    long output = usage.outputTokens() == null ? 0 : usage.outputTokens();
    long total = usage.totalTokens() == null ? input + output : usage.totalTokens();
    return new ImageReadingUsage(input, output, total);
  }

  private static <T> List<T> nullToEmpty(List<T> values) {
    return values == null ? List.of() : values;
  }

  private static ImageReadingResult.Failure failure(
      ImageReadingFailureType type, int httpStatus, String responseId, String message) {
    return new ImageReadingResult.Failure(type, httpStatus, responseId, message);
  }
}
