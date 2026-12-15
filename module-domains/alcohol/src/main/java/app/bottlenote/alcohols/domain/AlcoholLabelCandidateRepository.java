package app.bottlenote.alcohols.domain;

import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.common.annotation.DomainRepository;
import java.util.List;

@DomainRepository
public interface AlcoholLabelCandidateRepository {

  /**
   * 검색어 중 하나라도 영문명이나 한글명에 포함되는 삭제되지 않은 위스키를 조회한다.
   *
   * @param ageYears 있으면 숙성 연수가 같거나, 비어 있거나, 1~99의 숫자가 아닌 행만 남긴다
   */
  List<AlcoholLabelCandidateItem> findLabelCandidates(List<String> terms, Integer ageYears);
}
