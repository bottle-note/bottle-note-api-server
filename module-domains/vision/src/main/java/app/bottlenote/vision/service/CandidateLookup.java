package app.bottlenote.vision.service;

import app.bottlenote.alcohols.facade.AlcoholLabelCandidateFacade;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.vision.domain.CandidateAlcohol;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** alcohol 공개 계약으로 후보 주류를 조회해 점수화 대상으로 바꾼다. 순위와 재조회 판단은 매칭 단계가 맡는다. */
@Component
@RequiredArgsConstructor
class CandidateLookup {
  private final AlcoholLabelCandidateFacade alcoholLabelCandidateFacade;

  List<CandidateAlcohol> find(List<String> terms, Integer ageYears) {
    return alcoholLabelCandidateFacade
        .findLabelCandidates(new AlcoholLabelSearchInfo(terms, ageYears))
        .stream()
        .map(CandidateAlcohol::from)
        .toList();
  }
}
