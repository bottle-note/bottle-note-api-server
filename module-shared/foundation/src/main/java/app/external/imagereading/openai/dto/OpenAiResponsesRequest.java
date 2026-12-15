package app.external.imagereading.openai.dto;

import app.external.openai.OpenAiUserMessage;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/**
 * OpenAI POST /v1/responses 요청 본문 중 이미지 판독에 쓰는 부분.
 *
 * @see <a
 *     href="https://developers.openai.com/api/reference/resources/responses/methods/create">Create
 *     a model response</a>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OpenAiResponsesRequest(
    String model,
    List<OpenAiUserMessage> input,
    Text text,
    @JsonProperty("max_output_tokens") Integer maxOutputTokens,
    Reasoning reasoning,
    Boolean store) {

  public record Text(Format format) {}

  /** Structured Outputs 형식. type은 항상 json_schema다. */
  public record Format(String type, String name, Map<String, Object> schema, Boolean strict) {
    public static Format jsonSchema(String name, Map<String, Object> schema) {
      return new Format("json_schema", name, schema, true);
    }
  }

  public record Reasoning(String effort) {}
}
