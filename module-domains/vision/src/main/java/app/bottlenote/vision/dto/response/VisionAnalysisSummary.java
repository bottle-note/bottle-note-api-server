package app.bottlenote.vision.dto.response;

import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.VisionAnalysis;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 분석 기록 목록의 한 건.
 *
 * @param label 판독하지 못했거나 사진 판정에서 끝났으면 비어 있다
 * @param matchedAlcoholId 자동 확정한 주류. 확정하지 않았으면 비어 있다
 * @param candidateAlcoholIds 순위대로 나열한 후보 주류 ID
 */
public record VisionAnalysisSummary(
    Long id,
    VisionOutcome outcome,
    VisionStage failureStage,
    VisionFailureReason failureReason,
    BottleLabel label,
    Long matchedAlcoholId,
    List<Long> candidateAlcoholIds,
    int elapsedMs,
    LocalDateTime createAt) {

  public VisionAnalysisSummary {
    candidateAlcoholIds =
        candidateAlcoholIds == null ? List.of() : List.copyOf(candidateAlcoholIds);
  }

  public static VisionAnalysisSummary from(VisionAnalysis analysis) {
    return new VisionAnalysisSummary(
        analysis.getId(),
        analysis.getOutcome(),
        analysis.getFailureStage(),
        analysis.getFailureReason(),
        analysis.getLabel(),
        analysis.getMatchedAlcoholId(),
        analysis.getCandidateAlcoholIds(),
        analysis.getElapsedMs(),
        analysis.getCreateAt());
  }
}
