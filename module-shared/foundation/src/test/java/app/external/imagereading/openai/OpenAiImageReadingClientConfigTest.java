package app.external.imagereading.openai;

import static org.assertj.core.api.Assertions.assertThat;

import app.external.imagereading.ImageReadingClient;
import app.external.imagereading.openai.config.OpenAiImageReadingClientConfig;
import app.external.imagereading.openai.config.OpenAiImageReadingProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

@Tag("unit")
@DisplayName("OpenAiImageReadingClientConfig 단위 테스트")
class OpenAiImageReadingClientConfigTest {

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner()
          .withBean(RestClient.Builder.class, RestClient::builder)
          .withBean(ObjectMapper.class, ObjectMapper::new)
          .withUserConfiguration(OpenAiImageReadingClientConfig.class);

  @Test
  @DisplayName("설정이 없으면 기본 모델과 제한 시간으로 OpenAI 판독 클라이언트를 등록한다")
  void 기본_설정으로_클라이언트를_등록할_수_있다() {
    contextRunner.run(
        context -> {
          assertThat(context).hasSingleBean(ImageReadingClient.class);
          assertThat(context.getBean(ImageReadingClient.class))
              .isInstanceOf(DefaultOpenAiImageReadingClient.class);
          OpenAiImageReadingProperties properties =
              context.getBean(OpenAiImageReadingProperties.class);
          assertThat(properties.hasApiKey()).isFalse();
          assertThat(properties.getBaseUrl()).isEqualTo("https://api.openai.com");
          assertThat(properties.getModel()).isEqualTo("gpt-6-luna");
          assertThat(properties.getConnectTimeout()).isEqualTo(Duration.ofSeconds(3));
          assertThat(properties.getReadTimeout()).isEqualTo(Duration.ofSeconds(30));
        });
  }

  @Test
  @DisplayName("imagereading.openai 설정값으로 모델과 제한 시간을 바꿀 수 있다")
  void 설정값으로_모델과_제한_시간을_바꿀_수_있다() {
    contextRunner
        .withPropertyValues(
            "imagereading.openai.api-key=test-key",
            "imagereading.openai.model=gpt-6.3-astra",
            "imagereading.openai.connect-timeout=1s",
            "imagereading.openai.read-timeout=45s")
        .run(
            context -> {
              OpenAiImageReadingProperties properties =
                  context.getBean(OpenAiImageReadingProperties.class);
              assertThat(properties.hasApiKey()).isTrue();
              assertThat(properties.getModel()).isEqualTo("gpt-6.3-astra");
              assertThat(properties.getConnectTimeout()).isEqualTo(Duration.ofSeconds(1));
              assertThat(properties.getReadTimeout()).isEqualTo(Duration.ofSeconds(45));
            });
  }
}
