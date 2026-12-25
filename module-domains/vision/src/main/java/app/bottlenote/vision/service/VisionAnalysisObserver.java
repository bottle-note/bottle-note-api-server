package app.bottlenote.vision.service;

import app.bottlenote.vision.constant.VisionStage;
import java.util.Map;

/** 분석 요청 하나에서 시작한 단계와 실제 정렬에 쓴 점수만 전달한다. */
public interface VisionAnalysisObserver {
  VisionAnalysisObserver NONE = stage -> {};

  void onStageStarted(VisionStage stage);

  default void onCandidatesRanked(Map<Long, Double> scores) {}
}
