package app.bottlenote.vision.domain;

import app.bottlenote.vision.constant.VisionFailureReason;

/** 전처리 결과. 거절은 사용자가 고칠 수 있는 입력 문제이므로 예외 대신 값으로 돌려준다. */
public sealed interface PreprocessResult {

  record Accepted(NormalizedPhoto photo) implements PreprocessResult {}

  record Rejected(VisionFailureReason reason) implements PreprocessResult {}
}
