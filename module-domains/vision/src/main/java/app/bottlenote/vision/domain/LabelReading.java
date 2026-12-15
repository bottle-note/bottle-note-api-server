package app.bottlenote.vision.domain;

import app.bottlenote.vision.constant.VisionFailureReason;
import java.util.Objects;

/** 라벨 판독 결과. */
public sealed interface LabelReading {

  /**
   * @param model 공급자가 실제로 응답한 모델
   */
  record Read(BottleLabel label, String model, ModelUsage usage) implements LabelReading {
    public Read {
      Objects.requireNonNull(label, "label은 필수입니다");
      Objects.requireNonNull(model, "model은 필수입니다");
      Objects.requireNonNull(usage, "usage는 필수입니다");
    }
  }

  /**
   * @param message 원인 설명. 요청 본문과 인증 정보는 담지 않는다
   */
  record Failed(VisionFailureReason reason, String message) implements LabelReading {}
}
