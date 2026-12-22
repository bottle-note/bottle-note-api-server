package app.bottlenote.vision.product.dto.response;

import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.UserAnalysisAdmission.Quota;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.dto.response.UserVisionDetailItem;
import app.bottlenote.vision.service.LabelEvidence;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record UserVisionAnalysisResponse(
    @Schema(description = "분석 기록 ID") Long analysisId,
    @Schema(
            description = "분석 결과. FAILED는 HTTP 오류로만 반환합니다.",
            allowableValues = {"MATCHED", "CANDIDATES", "NO_MATCH", "NOT_BOTTLE", "UNREADABLE"})
        String outcome,
    @Schema(description = "MATCHED의 확정 주류. 삭제된 주류는 null입니다.") VisionAlcohol alcohol,
    @Schema(description = "CANDIDATES의 순위순 후보. 삭제된 주류는 제외합니다.") List<VisionAlcohol> candidates,
    @Schema(description = "읽은 라벨. 판독할 수 없으면 null입니다.") VisionLabel label,
    @Schema(description = "새로 위스키 추가 요청을 보낼 수 있는지 여부") boolean registrationAvailable,
    @Schema(description = "이미 이 분석으로 추가 요청을 접수했는지 여부") boolean registrationRequested,
    @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "분석 직후 잔여량. 상세 조회와 일시적인 한도 조회 장애 시 생략합니다.")
        VisionQuotaResponse quota,
    @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "상세 조회에서만 발급하는 분석 사진 URL. 5분 후 만료됩니다.")
        String photoUrl) {

  public static UserVisionAnalysisResponse from(VisionAnalysisResult result, Quota quota) {
    BottleLabel label =
        switch (result) {
          case VisionAnalysisResult.Matched matched -> matched.label();
          case VisionAnalysisResult.Candidates found -> found.label();
          case VisionAnalysisResult.NoMatch missing -> missing.label();
          default -> null;
        };
    List<VisionAlcohol> alcohols =
        switch (result) {
          case VisionAnalysisResult.Matched matched ->
              List.of(VisionAlcohol.from(matched.alcohol()));
          case VisionAnalysisResult.Candidates found ->
              found.candidates().stream().map(VisionAlcohol::from).toList();
          default -> List.of();
        };
    return assemble(
        result.report().analysisId(), result.outcome(), label, alcohols, false, quota, null);
  }

  public static UserVisionAnalysisResponse fromDetail(
      UserVisionDetailItem detail, List<VisionAlcohol> alcohols, String photoUrl) {
    return assemble(
        detail.analysisId(),
        detail.outcome(),
        detail.label(),
        alcohols,
        detail.requested(),
        null,
        photoUrl);
  }

  private static UserVisionAnalysisResponse assemble(
      Long analysisId,
      VisionOutcome outcome,
      BottleLabel label,
      List<VisionAlcohol> alcohols,
      boolean requested,
      Quota quota,
      String photoUrl) {
    return new UserVisionAnalysisResponse(
        analysisId,
        outcome.name(),
        outcome == VisionOutcome.MATCHED && !alcohols.isEmpty() ? alcohols.getFirst() : null,
        outcome == VisionOutcome.CANDIDATES ? alcohols : List.of(),
        VisionLabel.from(label),
        outcome.allowsRegistrationRequest() && !requested,
        requested,
        quota == null ? null : VisionQuotaResponse.from(quota),
        photoUrl);
  }

  public record VisionAlcohol(
      long alcoholId,
      String korName,
      String engName,
      @Schema(types = {"string", "null"}) String imageUrl,
      @Schema(
              types = {"string", "null"},
              description = "등록된 숙성 연수 원문")
          String age) {
    static VisionAlcohol from(CandidateAlcohol item) {
      return new VisionAlcohol(
          item.alcoholId(), item.korName(), item.engName(), item.imageUrl(), item.age());
    }
  }

  public record VisionLabel(
      @Schema(description = "판독한 제품명. 영문을 우선합니다.") String name,
      @Schema(
              types = {"integer", "null"},
              description = "판독한 숙성 연수. 불명확하면 null입니다.")
          Integer age,
      @Schema(description = "라벨에서 읽은 문구") String visibleText) {
    public static VisionLabel from(BottleLabel label) {
      if (label == null || !label.bottle() || !label.labelLegible()) return null;
      String name = label.englishName().isBlank() ? label.koreanName() : label.englishName();
      return new VisionLabel(name, LabelEvidence.ageYears(label), label.visibleText());
    }
  }
}
