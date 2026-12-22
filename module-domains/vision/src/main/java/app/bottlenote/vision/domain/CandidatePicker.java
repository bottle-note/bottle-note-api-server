package app.bottlenote.vision.domain;

import java.util.List;

/** 사진이 후보 중 어느 제품인지 고르는 외부 모델 포트. */
public interface CandidatePicker {

  default CandidatePick pick(NormalizedPhoto photo, List<CandidateAlcohol> candidates) {
    return pick(photo, candidates, () -> {});
  }

  /** 요청 준비가 끝난 뒤 실제 전송 직전에 beforeSend를 실행한다. */
  CandidatePick pick(NormalizedPhoto photo, List<CandidateAlcohol> candidates, Runnable beforeSend);
}
