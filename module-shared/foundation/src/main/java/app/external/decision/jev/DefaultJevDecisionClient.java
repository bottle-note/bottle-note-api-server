package app.external.decision.jev;

import app.external.decision.dto.request.DecisionRequest;
import app.external.decision.dto.response.DecisionFailureType;
import app.external.decision.dto.response.DecisionResult;
import app.external.decision.dto.response.DecisionResult.Failure;
import app.external.decision.http.AbstractHttpDecisionClient;
import app.external.decision.jev.config.JevProperties;
import app.external.decision.jev.v1.JevV1Mapper;
import app.external.http.HttpProviderTransport;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;

/** TypeSafe Jev 기반 결정 모델 클라이언트. 계약 변환은 {@link JevV1Mapper}에 위임한다. */
public class DefaultJevDecisionClient extends AbstractHttpDecisionClient {
  // Jev 공급자의 API 경로라서 계약 이름이 바뀌어도 그대로 둔다
  public static final String DECISION_PATH = "/v1/systemone";
  static final String REQUEST_ID_HEADER = "x-typesafe-request-id";

  private final JevV1Mapper mapper;

  public DefaultJevDecisionClient(
      HttpProviderTransport transport,
      JevV1Mapper mapper,
      JevProperties properties,
      ObjectMapper objectMapper) {
    super("Jev", transport, properties, objectMapper);
    this.mapper = mapper;
  }

  @Override
  protected Optional<Failure> validateConfiguration() {
    String model = properties().getModel();
    if (!mapper.supportsModel(model)) {
      return Optional.of(
          Failure.of(DecisionFailureType.UNSUPPORTED_VERSION, "설정된 모델을 지원하지 않습니다: " + model));
    }
    return Optional.empty();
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
