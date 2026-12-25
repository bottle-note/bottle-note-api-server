package app.bottlenote.vision.product.dto.response;

import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.UserAnalysisAdmission.Quota;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.product.dto.response.UserVisionAnalysisResponse.VisionAlcohol;
import app.bottlenote.vision.product.dto.response.UserVisionAnalysisResponse.VisionLabel;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;

@Schema(description = "라벨 분석 스트림의 completed 이벤트 데이터")
public record UserVisionStreamResponse(
    Long analysisId,
    @Schema(allowableValues = {"MATCHED", "CANDIDATES", "NO_MATCH", "NOT_BOTTLE", "UNREADABLE"})
        String outcome,
    VisionAlcohol alcohol,
    List<VisionStreamCandidate> candidates,
    VisionLabel label,
    boolean registrationAvailable,
    boolean registrationRequested,
    @JsonInclude(JsonInclude.Include.NON_NULL) VisionQuotaResponse quota) {

  public static UserVisionStreamResponse from(
      VisionAnalysisResult result, Quota quota, Map<Long, Double> scores) {
    var label =
        switch (result) {
          case VisionAnalysisResult.Matched match -> match.label();
          case VisionAnalysisResult.Candidates found -> found.label();
          case VisionAnalysisResult.NoMatch missing -> missing.label();
          default -> null;
        };
    return new UserVisionStreamResponse(
        result.report().analysisId(),
        result.outcome().name(),
        result instanceof VisionAnalysisResult.Matched match
            ? VisionAlcohol.from(match.alcohol())
            : null,
        result instanceof VisionAnalysisResult.Candidates found
            ? found.candidates().stream()
                .map(item -> VisionStreamCandidate.from(item, scores.get(item.alcoholId())))
                .toList()
            : List.of(),
        VisionLabel.from(label),
        result.outcome().allowsRegistrationRequest(),
        false,
        quota == null ? null : VisionQuotaResponse.from(quota));
  }

  public record VisionStreamCandidate(
      long alcoholId,
      String korName,
      String engName,
      @Schema(types = {"string", "null"}) String imageUrl,
      @Schema(types = {"string", "null"}) String age,
      @Schema(
              types = {"number", "null"},
              minimum = "0",
              maximum = "1",
              description = "정렬에 쓴 Decision 원점수입니다. 점수가 없거나 판정을 보류하면 null입니다. 합계는 1과 다를 수 있습니다.")
          Double decisionScore) {

    static VisionStreamCandidate from(CandidateAlcohol item, Double score) {
      return new VisionStreamCandidate(
          item.alcoholId(), item.korName(), item.engName(), item.imageUrl(), item.age(), score);
    }
  }
}
