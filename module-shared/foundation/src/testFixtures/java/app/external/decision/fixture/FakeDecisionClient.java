package app.external.decision.fixture;

import app.external.decision.DecisionClient;
import app.external.decision.dto.request.DecisionRequest;
import app.external.decision.dto.response.DecisionFailureType;
import app.external.decision.dto.response.DecisionResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * DecisionClient의 테스트 더블. 정한 결과를 돌려주고 받은 요청을 기록한다.
 *
 * <p>결과를 정하지 않았으면 운영 구현의 API Key 미설정과 같은 NOT_CONFIGURED 실패를 돌려준다.
 */
public class FakeDecisionClient implements DecisionClient {
  private final List<DecisionRequest> requests = new ArrayList<>();
  private DecisionResult result = notConfigured();

  @Override
  public DecisionResult evaluate(DecisionRequest request, Runnable beforeSend) {
    requests.add(Objects.requireNonNull(request, "request는 필수입니다"));
    if (!(result instanceof DecisionResult.Failure failure
        && failure.type() == DecisionFailureType.NOT_CONFIGURED)) {
      beforeSend.run();
    }
    return result;
  }

  /** 이후 호출에 돌려줄 결과를 정한다. */
  public FakeDecisionClient willReturn(DecisionResult result) {
    this.result = Objects.requireNonNull(result, "result는 필수입니다");
    return this;
  }

  public List<DecisionRequest> requests() {
    return List.copyOf(requests);
  }

  public void clear() {
    requests.clear();
    result = notConfigured();
  }

  private static DecisionResult notConfigured() {
    return DecisionResult.Failure.of(DecisionFailureType.NOT_CONFIGURED, "결과를 설정하지 않았습니다");
  }
}
