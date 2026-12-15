package app.external.decision;

import app.external.decision.dto.request.DecisionRequest;
import app.external.decision.dto.response.DecisionResult;

/**
 * 공급자 중립 결정(Decision) 모델 호출 계약. 공급자(Jev 등)를 교체해도 호출 측은 이 인터페이스만 의존한다.
 *
 * <p>공급자 오류는 예외 대신 {@link DecisionResult.Failure}로 반환한다.
 */
public interface DecisionClient {

  DecisionResult evaluate(DecisionRequest request);
}
