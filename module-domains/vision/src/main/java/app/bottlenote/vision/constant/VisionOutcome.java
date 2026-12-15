package app.bottlenote.vision.constant;

/** 분석 결과 종류. 저장하는 값은 vision_analyses.outcome과 같다. */
public enum VisionOutcome {
  MATCHED,
  CANDIDATES,
  NO_MATCH,
  UNREADABLE,
  NOT_BOTTLE,
  FAILED;

  /** 주류를 찾지 못한 분석에만 등록 요청을 받는다. */
  public boolean allowsRegistrationRequest() {
    return this == CANDIDATES || this == NO_MATCH;
  }
}
