package app.bottlenote.vision.domain;

import app.bottlenote.vision.constant.VisionOutcome;

/** 등록 요청을 만들 때 분석 기록에서 읽는 값. 단계 기록과 LLM 호출 같은 큰 컬럼은 담지 않는다. */
public record VisionRegistrationSource(
    Long analysisId, VisionOutcome outcome, BottleLabel label, String photoObjectKey) {
  public static VisionRegistrationSource from(VisionAnalysis analysis) {
    return new VisionRegistrationSource(
        analysis.getId(), analysis.getOutcome(), analysis.getLabel(), analysis.getPhotoObjectKey());
  }
}
