package app.external.openai;

import java.util.List;

/** OpenAI 입력 배열의 사용자 메시지. content에는 입력 파트를 순서대로 싣는다. */
public record OpenAiUserMessage(String role, List<OpenAiInputPart> content) {

  public OpenAiUserMessage {
    content = List.copyOf(content);
  }

  public static OpenAiUserMessage of(List<OpenAiInputPart> content) {
    return new OpenAiUserMessage("user", content);
  }
}
