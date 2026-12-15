package app.bottlenote.alcohols.facade;

import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import java.util.List;

/**
 * 라벨 판독 결과로 후보 주류를 찾는 공개 계약. 주종으로 거르지 않고 모든 주류를 대상으로 한다. 검색 방식은 이 계약 뒤에 숨기며 호출 측은 후보 목록만 받는다.
 *
 * <p>점수화와 확정 규칙은 호출 측이 소유한다. 후보 순서에는 의미가 없다.
 */
public interface AlcoholLabelCandidateFacade {

  /** 삭제되지 않은 주류 중 검색어와 숙성 연수 조건에 맞는 후보를 조회한다. */
  List<AlcoholLabelCandidateItem> findLabelCandidates(AlcoholLabelSearchInfo query);
}
