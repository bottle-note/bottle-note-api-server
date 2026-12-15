package app.external.decision.dto.response;

public record DecisionUsage(long inputTokens, long outputTokens) {

  public static DecisionUsage empty() {
    return new DecisionUsage(0, 0);
  }
}
