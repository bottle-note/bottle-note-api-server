package app.external.decision.openai.config;

import app.external.decision.DecisionClient;
import app.external.decision.openai.DefaultOpenAiDecisionClient;
import app.external.decision.openai.OpenAiDecisionsMapper;
import app.external.http.HttpProviderTransport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** {@code decision.provider=openai}일 때 OpenAI Decisions API를 결정 모델 공급자로 등록한다. */
@Configuration
@ConditionalOnProperty(prefix = "decision", name = "provider", havingValue = "openai")
@EnableConfigurationProperties(OpenAiDecisionsProperties.class)
public class OpenAiDecisionsClientConfig {

  @Bean
  public DecisionClient openAiDecisionClient(
      RestClient.Builder restClientBuilder,
      OpenAiDecisionsProperties properties,
      ObjectMapper objectMapper) {
    HttpProviderTransport transport =
        HttpProviderTransport.create(
            restClientBuilder, properties, DefaultOpenAiDecisionClient.DECISIONS_PATH);
    return new DefaultOpenAiDecisionClient(
        transport, new OpenAiDecisionsMapper(objectMapper), properties, objectMapper);
  }
}
