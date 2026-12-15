package app.bottlenote.vision.fixture;

import app.external.decision.DecisionClient;
import app.external.decision.dto.request.DecisionRequest;
import app.external.decision.dto.response.DecisionResult;
import java.util.ArrayList;
import java.util.List;

/** DecisionClient의 테스트 더블. foundation에 결정 모델 Fake가 없어 사진 판정 어댑터 검증용으로 둔다. */
public class FakeDecisionClient implements DecisionClient {
  private final List<DecisionRequest> requests = new ArrayList<>();
  private DecisionResult result;

  @Override
  public DecisionResult evaluate(DecisionRequest request) {
    requests.add(request);
    return result;
  }

  public void willReturn(DecisionResult result) {
    this.result = result;
  }

  public List<DecisionRequest> requests() {
    return List.copyOf(requests);
  }
}
