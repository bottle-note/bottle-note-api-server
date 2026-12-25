package app.bottlenote.alcohols.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.alcohols.domain.AlcoholLabelCandidateRepository;
import app.bottlenote.alcohols.domain.AlcoholLabelCatalogSource;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] [service] DefaultAlcoholLabelCandidateFacade")
class DefaultAlcoholLabelCandidateFacadeTest {

  private final RecordingRepository repository = new RecordingRepository();
  private final DefaultAlcoholLabelCandidateFacade facade =
      new DefaultAlcoholLabelCandidateFacade(repository, new AlcoholLabelCatalog(repository));

  @Test
  @DisplayName("조회 조건의 검색어와 숙성 연수를 그대로 저장소에 넘기고 결과를 돌려준다")
  void 검색어와_숙성_연수로_후보를_조회할_수_있다() {
    AlcoholLabelCandidateItem item =
        new AlcoholLabelCandidateItem(1L, "글렌피딕 12년", "Glenfiddich 12", "12", "Oak");
    repository.result = List.of(item);

    List<AlcoholLabelCandidateItem> result =
        facade.findLabelCandidates(new AlcoholLabelSearchInfo(List.of("Glenfiddich", "글렌피딕"), 12));

    assertThat(result).containsExactly(item);
    assertThat(repository.terms).containsExactly("Glenfiddich", "글렌피딕");
    assertThat(repository.ageYears).isEqualTo(12);
  }

  private static final class RecordingRepository
      implements AlcoholLabelCandidateRepository, AlcoholLabelCatalogSource {
    @Override
    public Data load(int limit) {
      return new Data(true, true, result);
    }

    @Override
    public List<AlcoholLabelCandidateItem> find(AlcoholLabelSearchInfo query) {
      return findLabelCandidates(query.terms(), query.ageYears());
    }

    private List<AlcoholLabelCandidateItem> result = List.of();
    private List<String> terms;
    private Integer ageYears;

    @Override
    public List<AlcoholLabelCandidateItem> findLabelCandidates(
        List<String> terms, Integer ageYears) {
      this.terms = terms;
      this.ageYears = ageYears;
      return result;
    }
  }
}
