package app.bottlenote.vision.constant;

import java.util.Optional;

/** 사진 판정의 선택지. 설명은 프롬프트가 소유하고 여기서는 판정 이후의 분기만 정한다. */
public enum PhotoGateChoice {
  READY(null),
  NO_BOTTLE(VisionOutcome.NOT_BOTTLE),
  UNREADABLE_LABEL(VisionOutcome.UNREADABLE),
  UNCERTAIN(null);

  private final VisionOutcome stopOutcome;

  PhotoGateChoice(VisionOutcome stopOutcome) {
    this.stopOutcome = stopOutcome;
  }

  /** 기준값 이상의 확률이면 라벨 판독 없이 끝낼 결과. 판독으로 넘기는 선택지는 비어 있다. */
  public Optional<VisionOutcome> stopOutcome() {
    return Optional.ofNullable(stopOutcome);
  }
}
