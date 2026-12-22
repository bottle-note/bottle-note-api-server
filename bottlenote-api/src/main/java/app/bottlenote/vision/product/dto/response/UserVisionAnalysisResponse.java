package app.bottlenote.vision.product.dto.response;

import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record UserVisionAnalysisResponse(
    @Schema(description = "분석 기록 ID") Long analysisId,
    @Schema(
            description = "분석 결과. FAILED는 HTTP 오류로만 반환합니다.",
            allowableValues = {"MATCHED", "CANDIDATES", "NO_MATCH", "NOT_BOTTLE", "UNREADABLE"})
        String outcome,
    @Schema(description = "MATCHED일 때 확정한 주류. 그 외에는 null입니다.") VisionAlcohol alcohol,
    @Schema(description = "CANDIDATES일 때 추천 순서대로 표시할 주류. 그 외에는 빈 배열입니다.")
        List<VisionAlcohol> candidates) {

  public record VisionAlcohol(long alcoholId, String korName, String engName) {
    static VisionAlcohol from(CandidateAlcohol item) {
      return new VisionAlcohol(item.alcoholId(), item.korName(), item.engName());
    }
  }

  public static UserVisionAnalysisResponse from(VisionAnalysisResult result) {
    return new UserVisionAnalysisResponse(
        result.report().analysisId(),
        result.outcome().name(),
        result instanceof VisionAnalysisResult.Matched matched
            ? VisionAlcohol.from(matched.alcohol())
            : null,
        result instanceof VisionAnalysisResult.Candidates found
            ? found.candidates().stream().map(VisionAlcohol::from).toList()
            : List.of());
  }
}
