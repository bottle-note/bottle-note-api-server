package app.bottlenote.alcohols.service;

import app.bottlenote.alcohols.domain.AlcoholLabelCandidateRepository;
import app.bottlenote.alcohols.facade.AlcoholLabelCandidateFacade;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.common.annotation.FacadeService;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@FacadeService
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DefaultAlcoholLabelCandidateFacade implements AlcoholLabelCandidateFacade {

  private final AlcoholLabelCandidateRepository alcoholLabelCandidateRepository;
  private final AlcoholLabelCatalog catalog;

  @Override
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public List<AlcoholLabelCandidateItem> findFromCatalog(AlcoholLabelSearchInfo query) {
    return catalog.find(Objects.requireNonNull(query));
  }

  @Override
  public List<AlcoholLabelCandidateItem> findLabelCandidates(AlcoholLabelSearchInfo query) {
    Objects.requireNonNull(query, "query는 필수입니다");
    return alcoholLabelCandidateRepository.findLabelCandidates(query.terms(), query.ageYears());
  }
}
