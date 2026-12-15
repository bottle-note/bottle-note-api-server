package app.bottlenote.vision.domain;

/** 모델 호출의 토큰 사용량. */
public record ModelUsage(long inputTokens, long outputTokens) {

  public static ModelUsage none() {
    return new ModelUsage(0, 0);
  }

  public ModelUsage plus(ModelUsage other) {
    return new ModelUsage(inputTokens + other.inputTokens, outputTokens + other.outputTokens);
  }
}
