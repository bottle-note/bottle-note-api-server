package app.bottlenote.vision.service;

import static app.bottlenote.vision.service.ProductMatcherTest.label;
import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.alcohols.fixture.FakeAlcoholLabelCandidateFacade;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.StageRecord;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** 파일럿 ProductLookupServiceTest의 카탈로그 조회 케이스를 alcohol 공개 계약과 매칭 단계 기준으로 옮겼다. */
@Tag("unit")
@DisplayName("[unit] [service] 후보 조회와 점수화 단계")
class LabelMatchingStageTest {
  private static final List<String> GLENALLACHIE = List.of("glenallachie");

  private final FakeAlcoholLabelCandidateFacade facade = new FakeAlcoholLabelCandidateFacade();
  private final LabelMatchingStage stage = new LabelMatchingStage(new CandidateLookup(facade));

  @Test
  @DisplayName("후보 조회에 검색어와 숙성 연수를 함께 넘기고 조회한 후보로 제품을 확정한다")
  void 카탈로그_조회에_이름과_숙성_연수를_함께_전달한다() {
    AlcoholLabelCandidateItem product =
        new AlcoholLabelCandidateItem(279L, "글렌알라키 8년", "GlenAllachie 8yo", null, "Oloroso Sherry");
    facade.respond(new AlcoholLabelSearchInfo(GLENALLACHIE, 8), List.of(product));

    VisionAnalysisResult result =
        match(
            new BottleLabel(true, true, "GlenAllachie 8yo", "", "", "Oloroso Sherry Cask", "", ""));

    assertThat(result)
        .isInstanceOfSatisfying(
            VisionAnalysisResult.Matched.class,
            matched -> assertThat(matched.alcohol()).isEqualTo(CandidateAlcohol.from(product)));
    assertThat(facade.queries()).containsExactly(new AlcoholLabelSearchInfo(GLENALLACHIE, 8));
  }

  @Test
  @DisplayName("연수로 좁힌 후보가 없으면 연수 조건 없이 이름으로 다시 조회한다")
  void 연수로_좁힌_후보가_없으면_이름으로_다시_조회한다() {
    AlcoholLabelCandidateItem otherAge =
        new AlcoholLabelCandidateItem(18L, "글렌알라키 18년", "GlenAllachie 18yo", "18", null);
    facade.respond(AlcoholLabelSearchInfo.of(GLENALLACHIE), List.of(otherAge));

    VisionAnalysisResult result = match(label("GlenAllachie 8yo", "", ""));

    assertThat(result)
        .isInstanceOfSatisfying(
            VisionAnalysisResult.Candidates.class,
            candidates ->
                assertThat(candidates.candidates())
                    .containsExactly(CandidateAlcohol.from(otherAge)));
    assertThat(facade.queries())
        .containsExactly(
            new AlcoholLabelSearchInfo(GLENALLACHIE, 8), AlcoholLabelSearchInfo.of(GLENALLACHIE));
  }

  @Test
  @DisplayName("연수 조건으로 점수화에 남는 후보가 있으면 다시 조회하지 않고 조회마다 한 번만 점수화한다")
  void 연수로_좁힌_후보가_있으면_다시_조회하지_않는다() {
    AlcoholLabelCandidateItem aged =
        new AlcoholLabelCandidateItem(279L, "글렌알라키 8년", "GlenAllachie 8yo", "8", null);
    facade.respond(new AlcoholLabelSearchInfo(GLENALLACHIE, 8), List.of(aged));

    VisionAnalysisResult result = match(label("GlenAllachie 8yo", "", ""));

    assertThat(facade.queries()).hasSize(1);
    assertThat(stages(result))
        .containsExactly(VisionStage.EVIDENCE, VisionStage.CANDIDATE_LOOKUP, VisionStage.SCORING);
  }

  @Test
  @DisplayName("연수 조건 조회에 행이 있어도 점수화에서 모두 빠지면 연수 조건 없이 다시 조회한다")
  void 점수화에서_모두_빠지면_다시_조회한다() {
    AlcoholLabelCandidateItem unrelated =
        new AlcoholLabelCandidateItem(1L, "맥캘란 8년", "Macallan 8yo", "8", null);
    AlcoholLabelCandidateItem otherAge =
        new AlcoholLabelCandidateItem(18L, "글렌알라키 18년", "GlenAllachie 18yo", "18", null);
    facade.respond(new AlcoholLabelSearchInfo(GLENALLACHIE, 8), List.of(unrelated));
    facade.respond(AlcoholLabelSearchInfo.of(GLENALLACHIE), List.of(otherAge));

    VisionAnalysisResult result = match(label("GlenAllachie 8yo", "", ""));

    assertThat(result).isInstanceOf(VisionAnalysisResult.Candidates.class);
    assertThat(stages(result))
        .containsExactly(
            VisionStage.EVIDENCE,
            VisionStage.CANDIDATE_LOOKUP,
            VisionStage.SCORING,
            VisionStage.CANDIDATE_LOOKUP,
            VisionStage.SCORING);
  }

  private VisionAnalysisResult match(BottleLabel label) {
    return stage.match(label, new AnalysisTrace());
  }

  private static List<VisionStage> stages(VisionAnalysisResult result) {
    return result.report().stages().stream().map(StageRecord::stage).toList();
  }
}
