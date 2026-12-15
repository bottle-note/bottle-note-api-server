package app.external.decision.openai;

import app.external.decision.dto.request.DecisionRequest;
import app.external.decision.dto.response.DecisionResult;
import app.external.decision.http.AbstractHttpDecisionClient;
import app.external.decision.openai.config.OpenAiDecisionsProperties;
import app.external.http.HttpProviderTransport;
import com.fasterxml.jackson.databind.ObjectMapper;

/** OpenAI Decisions API 기반 결정 모델 클라이언트. 계약 변환은 {@link OpenAiDecisionsMapper}에 위임한다. */
public class DefaultOpenAiDecisionClient extends AbstractHttpDecisionClient {
  public static final String DECISIONS_PATH = "/v1/decisions";
  static final String REQUEST_ID_HEADER = "x-request-id";

  private final OpenAiDecisionsMapper mapper;

  public DefaultOpenAiDecisionClient(
      HttpProviderTransport transport,
      OpenAiDecisionsMapper mapper,
      OpenAiDecisionsProperties properties,
      ObjectMapper objectMapper) {
    super("OpenAI", transport, properties, objectMapper);
    this.mapper = mapper;
  }

  @Override
  protected String requestIdHeader() {
    return REQUEST_ID_HEADER;
  }

  @Override
  protected Object toProviderRequest(DecisionRequest request) {
    return mapper.toRequest(request, properties().getModel());
  }

  @Override
  protected DecisionResult.Success toResult(String body, DecisionRequest request) {
    return mapper.toResult(body, request);
  }
}
