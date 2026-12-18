package app.bottlenote.vision.domain;

import app.bottlenote.vision.constant.VisionFailureReason;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Objects;

/** 라벨 판독 결과. */
public sealed interface LabelReading {

  /**
   * @param model 공급자가 실제로 응답한 모델
   */
  record Read(BottleLabel label, String model, ModelUsage usage, @JsonIgnore LlmExchange exchange)
      implements LabelReading {
    public Read(BottleLabel label, String model, ModelUsage usage) {
      this(label, model, usage, null);
    }

    public Read {
      Objects.requireNonNull(label, "label은 필수입니다");
      Objects.requireNonNull(model, "model은 필수입니다");
      Objects.requireNonNull(usage, "usage는 필수입니다");
    }
  }

  /**
   * @param message 원인 설명. 요청 본문과 인증 정보는 담지 않는다
   * @param respondedModel 공급자가 응답했지만 출력을 받아들이지 않았을 때 응답한 모델. 응답이 없었으면 비어 있다
   * @param usage 응답에 담긴 토큰 사용량. 응답이 없었으면 0이다
   */
  record Failed(
      VisionFailureReason reason,
      String message,
      String respondedModel,
      ModelUsage usage,
      LlmExchange exchange)
      implements LabelReading {
    public Failed(
        VisionFailureReason reason, String message, String respondedModel, ModelUsage usage) {
      this(reason, message, respondedModel, usage, null);
    }

    public Failed {
      Objects.requireNonNull(reason, "reason은 필수입니다");
      Objects.requireNonNull(usage, "usage는 필수입니다");
    }

    /** 공급자 응답을 받지 못한 실패. */
    public static Failed withoutResponse(VisionFailureReason reason, String message) {
      return new Failed(reason, message, null, ModelUsage.none());
    }
  }
}
