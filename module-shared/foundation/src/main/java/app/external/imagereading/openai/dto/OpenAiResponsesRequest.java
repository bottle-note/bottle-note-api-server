package app.external.imagereading.openai.dto;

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
    List<Message> input,
    Text text,
    @JsonProperty("max_output_tokens") Integer maxOutputTokens,
    Reasoning reasoning,
    Boolean store) {

  /** content에는 input_text와 input_image 파트를 순서대로 싣는다. */
  public record Message(String role, List<Object> content) {
    public static Message user(List<Object> content) {
      return new Message("user", content);
    }
  }

  public record InputText(String type, String text) {
    public static InputText of(String text) {
      return new InputText("input_text", text);
    }
  }

  /** image_url은 base64 data URL이다. */
  public record InputImage(String type, @JsonProperty("image_url") String imageUrl) {
    public static InputImage of(String dataUrl) {
      return new InputImage("input_image", dataUrl);
    }
  }

  public record Text(Format format) {}

  /** Structured Outputs 형식. type은 항상 json_schema다. */
  public record Format(String type, String name, Map<String, Object> schema, Boolean strict) {
    public static Format jsonSchema(String name, Map<String, Object> schema) {
      return new Format("json_schema", name, schema, true);
    }
  }

  public record Reasoning(String effort) {}
}
