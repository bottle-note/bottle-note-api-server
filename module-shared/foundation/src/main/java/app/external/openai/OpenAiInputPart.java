package app.external.openai;

import app.external.media.InputImage;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * OpenAI 사용자 메시지 content의 입력 파트. Decisions와 Responses API가 같은 형식을 쓴다.
 *
 * @see <a
 *     href="https://developers.openai.com/api/reference/resources/decisions/methods/create">Create
 *     a decision</a>
 * @see <a
 *     href="https://developers.openai.com/api/reference/resources/responses/methods/create">Create
 *     a model response</a>
 */
public sealed interface OpenAiInputPart {

  String type();

  record Text(String type, String text) implements OpenAiInputPart {
    public static Text of(String text) {
      return new Text("input_text", text);
    }
  }

  /** image_url은 base64 data URL이다. */
  record Image(String type, @JsonProperty("image_url") String imageUrl) implements OpenAiInputPart {
    public static Image of(InputImage image) {
      return new Image("input_image", image.toDataUrl());
    }
  }
}
