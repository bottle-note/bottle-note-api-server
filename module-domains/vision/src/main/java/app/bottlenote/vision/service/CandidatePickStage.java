package app.bottlenote.vision.service;

import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.CandidatePick;
import app.bottlenote.vision.domain.CandidatePicker;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 후보 고르기 단계. 후보가 둘 이상이면 결정 모델에 사진이 어느 후보인지 묻고 그 확률 순서로 후보를 다시 줄 세운다.
 *
 * <p>순서만 바꾸고 확정(MATCHED)으로 올리지 않는다. 확률이 보정되었는지 평가하기 전이라 틀린 확정이 등록 요청 경로를 막을 수 있어서다. 모델이 후보 중에
 * 없다거나(NONE) 구분할 수 없다고(AMBIGUOUS) 답하거나, 고른 후보와 포장만 다른 후보가 있거나, 호출이 실패하면 글자 점수 순서를 그대로 둔다.
 */
@Component
@RequiredArgsConstructor
class CandidatePickStage {
  private final CandidatePicker candidatePicker;
  private final VisionProperties properties;

  private CandidatePick pick(
      NormalizedPhoto photo, List<CandidateAlcohol> candidates, AnalysisTrace trace) {
    try {
      return trace
          .session()
          .callModel(() -> candidatePicker.pick(photo, candidates, trace.beforeSend()));
    } catch (VisionException e) {
      // 이미 전송한 라벨 판독은 유지하고, 한도를 재확인하지 못한 추가 모델 호출만 생략한다.
      if (e.getExceptionCode() != VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE
          || !Boolean.TRUE.equals(trace.session().charged())) throw e;
      return new CandidatePick.Unavailable("QUOTA_UNAVAILABLE", ModelUsage.none());
    }
  }

  List<CandidateAlcohol> reorder(
      NormalizedPhoto photo, List<CandidateAlcohol> candidates, AnalysisTrace trace) {
    if (!properties.candidatePick().enabled()
        || candidates.size() < 2
        || !trace.session().canStartPick()) {
      return candidates;
    }
    CandidatePick pick =
        trace.run(
            VisionStage.CANDIDATE_PICK,
            () -> pick(photo, candidates, trace),
            result ->
                result instanceof CandidatePick.Picked
                    ? StageOutcome.COMPLETED
                    : StageOutcome.FAILED);
    trace.candidatePick(pick);
    if (!(pick instanceof CandidatePick.Picked picked)
        || picked.choice() == null
        || hasTwin(picked.choice(), candidates)) {
      return candidates;
    }
    trace.ranked(picked);
    // 같은 확률이면 글자 점수 순서를 유지한다. 정렬은 안정적이다
    return candidates.stream()
        .sorted(
            Comparator.comparingDouble(
                    (CandidateAlcohol candidate) ->
                        picked.probabilities().getOrDefault(candidate.alcoholId(), 0.0))
                .reversed())
        .toList();
  }

  // 이름 낱말(구형·신형·포장 같은 설명어는 빠진다), 숙성 연수, 캐스크가 같은 후보는 사진 한 장의 글자로 가릴 수 없다.
  // 모델이 그중 하나를 골라도 근거가 없으므로 글자 점수 순서를 그대로 둔다
  private static boolean hasTwin(long chosenId, List<CandidateAlcohol> candidates) {
    CandidateAlcohol chosen =
        candidates.stream().filter(c -> c.alcoholId() == chosenId).findFirst().orElse(null);
    if (chosen == null) return false;
    return candidates.stream()
        .filter(c -> c.alcoholId() != chosenId)
        .anyMatch(
            c ->
                LabelEvidence.tokens(c.engName()).equals(LabelEvidence.tokens(chosen.engName()))
                    && java.util.Objects.equals(strip(c.age()), strip(chosen.age()))
                    && java.util.Objects.equals(strip(c.cask()), strip(chosen.cask())));
  }

  private static String strip(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }
}
