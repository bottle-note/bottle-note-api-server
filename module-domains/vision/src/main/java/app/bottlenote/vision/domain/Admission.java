package app.bottlenote.vision.domain;

import app.bottlenote.vision.constant.VisionFailureReason;

/** 분석 한도 확인 결과. */
public sealed interface Admission {

  /**
   * @param slotToken 동시 실행 자리를 돌려줄 때 쓰는 값
   */
  record Granted(String slotToken) implements Admission {}

  record Rejected(VisionFailureReason reason) implements Admission {}
}
