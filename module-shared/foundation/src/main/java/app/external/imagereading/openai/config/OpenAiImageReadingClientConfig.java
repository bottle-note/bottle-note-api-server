package app.external.imagereading.openai.config;

import app.external.imagereading.ImageReadingClient;
import app.external.imagereading.openai.DefaultOpenAiImageReadingClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** OpenAI Responses API를 이미지 판독 공급자로 등록한다. */
@Configuration
@EnableConfigurationProperties(OpenAiImageReadingProperties.class)
public class OpenAiImageReadingClientConfig {

  @Bean
  public ImageReadingClient openAiImageReadingClient(
      RestClient.Builder restClientBuilder,
      OpenAiImageReadingProperties properties,
      ObjectMapper objectMapper) {
    return DefaultOpenAiImageReadingClient.create(restClientBuilder, properties, objectMapper);
  }
}
