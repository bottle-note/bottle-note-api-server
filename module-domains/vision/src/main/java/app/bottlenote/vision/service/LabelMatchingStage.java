package app.bottlenote.vision.service;

import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.LabelSearch;
import app.bottlenote.vision.domain.ProductMatch;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 단서 추출, 후보 조회, 점수화 단계. 후보 조회와 점수화의 결과는 카탈로그가 바뀌면 달라지므로 캐시하지 않는다. */
@Component
@RequiredArgsConstructor
class LabelMatchingStage {
  private final CandidateLookup candidateLookup;

  VisionAnalysisResult match(BottleLabel label, AnalysisTrace trace) {
    LabelSearch search =
        trace.run(
            VisionStage.EVIDENCE, () -> LabelEvidence.search(label), s -> StageOutcome.COMPLETED);
    if (search.queryTerms().isEmpty()) {
      return new VisionAnalysisResult.NoMatch(trace.report(), label);
    }
    ProductMatch match = lookupAndRank(search, search.ageYears(), trace);
    // 연수 조건으로 순위에 남은 후보가 없으면 파일럿처럼 연수 조건 없이 한 번 더 조회한다
    if (search.ageYears() != null && match.products().isEmpty()) {
      match = lookupAndRank(search, null, trace);
    }
    return toResult(label, match, trace);
  }

  private ProductMatch lookupAndRank(LabelSearch search, Integer ageYears, AnalysisTrace trace) {
    List<CandidateAlcohol> candidates =
        trace.run(
            VisionStage.CANDIDATE_LOOKUP,
            () -> candidateLookup.find(search.queryTerms(), ageYears, trace.session().streaming()),
            found -> StageOutcome.COMPLETED);
    return trace.run(
        VisionStage.SCORING,
        () -> ProductMatcher.rank(search, candidates),
        ranked -> StageOutcome.COMPLETED);
  }

  private static VisionAnalysisResult toResult(
      BottleLabel label, ProductMatch match, AnalysisTrace trace) {
    if (match.automatic()) {
      return new VisionAnalysisResult.Matched(trace.report(), label, match.products().getFirst());
    }
    if (match.products().isEmpty()) {
      return new VisionAnalysisResult.NoMatch(trace.report(), label);
    }
    return new VisionAnalysisResult.Candidates(trace.report(), label, match.products());
  }
}
