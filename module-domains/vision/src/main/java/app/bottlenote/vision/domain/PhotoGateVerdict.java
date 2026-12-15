package app.bottlenote.vision.domain;

import app.bottlenote.vision.constant.PhotoGateChoice;

/** 사진 판정 결과. 판정 실패는 분석을 멈추지 않으므로 예외 대신 값으로 돌려준다. */
public sealed interface PhotoGateVerdict {

  ModelUsage usage();

  /**
   * @param probability 고른 선택지에 준 확률. 0 이상 1 이하다
   */
  record Judged(PhotoGateChoice choice, double probability, ModelUsage usage)
      implements PhotoGateVerdict {
    public Judged {
      if (!isProbability(probability)) {
        throw new IllegalArgumentException("확률은 0 이상 1 이하의 유한한 값이어야 합니다");
      }
    }

    public static boolean isProbability(double value) {
      return Double.isFinite(value) && value >= 0 && value <= 1;
    }
  }

  /**
   * @param cause 판정하지 못한 원인. 공급자 실패 유형이나 응답 계약 위반을 담는다
   */
  record Unavailable(String cause, ModelUsage usage) implements PhotoGateVerdict {}
}
