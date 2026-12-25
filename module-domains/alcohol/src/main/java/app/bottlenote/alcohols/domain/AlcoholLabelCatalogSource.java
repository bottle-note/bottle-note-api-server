package app.bottlenote.alcohols.domain;

import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.common.annotation.DomainRepository;
import java.util.List;

@DomainRepository
public interface AlcoholLabelCatalogSource {
  record Data(boolean splitHangul, boolean foldAccents, List<AlcoholLabelCandidateItem> rows) {}

  Data load(int limit);

  List<AlcoholLabelCandidateItem> find(AlcoholLabelSearchInfo query);
}
