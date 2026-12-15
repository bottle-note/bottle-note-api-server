package app.external.decision.http;

import app.external.decision.dto.response.DecisionFailureType;
import lombok.Getter;

/** 공급자 계약 위반. 클라이언트 경계 밖으로 나가지 않고 Failure로 변환된다. */
@Getter
public class DecisionContractException extends RuntimeException {
  private final DecisionFailureType type;

  public DecisionContractException(DecisionFailureType type, String message) {
    this(type, message, null);
  }

  public DecisionContractException(DecisionFailureType type, String message, Throwable cause) {
    super(message, cause);
    this.type = type;
  }

  public static DecisionContractException invalidResponse(String message) {
    return new DecisionContractException(DecisionFailureType.INVALID_RESPONSE, message);
  }
}
