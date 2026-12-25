package app.bottlenote.alcohols.fixture;

import app.bottlenote.alcohols.facade.AlcoholLabelCandidateFacade;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AlcoholLabelCandidateFacade의 테스트 더블. 조회 조건별로 준비한 후보를 돌려주고 받은 조건을 기록한다.
 *
 * <p>검색 규칙은 재현하지 않는다. 준비하지 않은 조건에는 빈 목록을 돌려준다.
 */
public class FakeAlcoholLabelCandidateFacade implements AlcoholLabelCandidateFacade {

  private final Map<AlcoholLabelSearchInfo, List<AlcoholLabelCandidateItem>> responses =
      new HashMap<>();
  private final List<AlcoholLabelSearchInfo> queries = new ArrayList<>();

  /** 지정한 조회 조건에 돌려줄 후보를 준비한다. */
  public void respond(AlcoholLabelSearchInfo query, List<AlcoholLabelCandidateItem> candidates) {
    responses.put(query, List.copyOf(candidates));
  }

  public List<AlcoholLabelSearchInfo> queries() {
    return List.copyOf(queries);
  }

  public void clear() {
    responses.clear();
    queries.clear();
  }

  @Override
  public List<AlcoholLabelCandidateItem> findLabelCandidates(AlcoholLabelSearchInfo query) {
    queries.add(query);
    return responses.getOrDefault(query, List.of());
  }

  @Override
  public List<AlcoholLabelCandidateItem> findFromCatalog(AlcoholLabelSearchInfo query) {
    return findLabelCandidates(query);
  }
}
