package app.bottlenote.vision.service;

import app.bottlenote.alcohols.facade.AlcoholLabelCandidateFacade;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.LabelSearch;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** alcohol 공개 계약으로 후보 주류를 조회한다. */
@Component
@RequiredArgsConstructor
class CandidateLookup {
  private final AlcoholLabelCandidateFacade alcoholLabelCandidateFacade;

  /**
   * 검색어와 숙성 연수로 조회한다. 연수로 좁힌 후보가 점수화에서 모두 빠지면 연수 조건 없이 한 번 더 조회한다. 파일럿의 재조회 규칙이며 계약은 이 재조회를 하지 않는다.
   */
  List<CandidateAlcohol> find(LabelSearch search) {
    List<CandidateAlcohol> candidates = query(search.queryTerms(), search.ageYears());
    if (search.ageYears() == null
        || !ProductMatcher.rank(search, candidates).products().isEmpty()) {
      return candidates;
    }
    return query(search.queryTerms(), null);
  }

  private List<CandidateAlcohol> query(List<String> terms, Integer ageYears) {
    return alcoholLabelCandidateFacade
        .findLabelCandidates(new AlcoholLabelSearchInfo(terms, ageYears))
        .stream()
        .map(CandidateAlcohol::from)
        .toList();
  }
}
