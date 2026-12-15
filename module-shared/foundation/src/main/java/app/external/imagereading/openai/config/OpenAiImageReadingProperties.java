package app.external.imagereading.openai.config;

import app.external.http.HttpProviderProperties;
import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** OpenAI Responses API 기반 이미지 판독 설정. API Key가 없으면 호출 시 NOT_CONFIGURED 실패를 반환한다. */
@Getter
@Setter
@ConfigurationProperties(prefix = "imagereading.openai")
public class OpenAiImageReadingProperties extends HttpProviderProperties {
  private String model = "gpt-6-luna";
  private Integer maxOutputTokens = 700;

  /**
   * 추론 강도. max_output_tokens에 추론 토큰이 포함되므로 공급자 기본값(medium)으로 두면 출력이 잘릴 수 있어 파일럿과 같은 low를 기본으로 보낸다.
   * 비우면 요청에서 뺀다.
   */
  private String reasoningEffort = "low";

  public OpenAiImageReadingProperties() {
    super("https://api.openai.com", Duration.ofSeconds(3), Duration.ofSeconds(30));
  }
}
