package app.external.decision.jev.config;

import app.external.decision.DecisionClient;
import app.external.decision.jev.DefaultJevDecisionClient;
import app.external.decision.jev.v1.JevV1Mapper;
import app.external.http.HttpProviderTransport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** {@code decision.provider}가 jev이거나 비어 있을 때 Jev를 결정 모델 공급자로 등록한다. */
@Configuration
@ConditionalOnProperty(
    prefix = "decision",
    name = "provider",
    havingValue = "jev",
    matchIfMissing = true)
@EnableConfigurationProperties(JevProperties.class)
public class JevClientConfig {

  @Bean
  public DecisionClient jevDecisionClient(
      RestClient.Builder restClientBuilder, JevProperties properties, ObjectMapper objectMapper) {
    HttpProviderTransport transport =
        HttpProviderTransport.create(
            restClientBuilder, properties, DefaultJevDecisionClient.DECISION_PATH);
    return new DefaultJevDecisionClient(
        transport, new JevV1Mapper(objectMapper), properties, objectMapper);
  }
}
