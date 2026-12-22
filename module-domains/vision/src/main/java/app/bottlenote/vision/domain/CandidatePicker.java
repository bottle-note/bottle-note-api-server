package app.bottlenote.vision.domain;

import java.util.List;

/** 사진이 후보 중 어느 제품인지 고르는 외부 모델 포트. */
public interface CandidatePicker {

  /**
   * @param seed 선택지 순서를 섞는 기준. 같은 사진은 같은 순서로 묻는다
   */
  CandidatePick pick(NormalizedPhoto photo, List<CandidateAlcohol> candidates);

  default CandidatePick pick(
      NormalizedPhoto photo, List<CandidateAlcohol> candidates, Runnable beforeSend) {
    beforeSend.run();
    return pick(photo, candidates);
  }
}
