package app.external.decision;

import app.external.decision.dto.request.DecisionRequest;
import app.external.decision.dto.response.DecisionResult;

/**
 * 공급자 중립 결정(Decision) 모델 호출 계약. 공급자(Jev 등)를 교체해도 호출 측은 이 인터페이스만 의존한다.
 *
 * <p>공급자 오류는 예외 대신 {@link DecisionResult.Failure}로 반환한다.
 */
public interface DecisionClient {

  default DecisionResult evaluate(DecisionRequest request) {
    return evaluate(request, () -> {});
  }

  /** 설정과 직렬화 검사를 통과한 뒤 HTTP 전송 직전에 beforeSend를 실행한다. */
  DecisionResult evaluate(DecisionRequest request, Runnable beforeSend);
}
