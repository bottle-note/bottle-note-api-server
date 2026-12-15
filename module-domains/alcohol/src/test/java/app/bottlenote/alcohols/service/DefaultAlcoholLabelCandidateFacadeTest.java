package app.bottlenote.alcohols.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.alcohols.domain.AlcoholLabelCandidateRepository;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateQuery;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] [service] DefaultAlcoholLabelCandidateFacade")
class DefaultAlcoholLabelCandidateFacadeTest {

  private final RecordingRepository repository = new RecordingRepository();
  private final DefaultAlcoholLabelCandidateFacade facade =
      new DefaultAlcoholLabelCandidateFacade(repository);

  @Test
  @DisplayName("조회 조건의 검색어와 숙성 연수를 그대로 저장소에 넘기고 결과를 돌려준다")
  void 검색어와_숙성_연수로_후보를_조회할_수_있다() {
    AlcoholLabelCandidateItem item =
        new AlcoholLabelCandidateItem(1L, "글렌피딕 12년", "Glenfiddich 12", "12", "Oak");
    repository.result = List.of(item);

    List<AlcoholLabelCandidateItem> result =
        facade.findLabelCandidates(
            new AlcoholLabelCandidateQuery(List.of("Glenfiddich", "글렌피딕"), 12));

    assertThat(result).containsExactly(item);
    assertThat(repository.terms).containsExactly("Glenfiddich", "글렌피딕");
    assertThat(repository.ageYears).isEqualTo(12);
  }

  @Test
  @DisplayName("검색어가 없거나 8개를 넘으면 조회 조건을 만들 수 없다")
  void 검색어_개수가_범위를_벗어나면_거부한다() {
    List<String> nine = new ArrayList<>(Collections.nCopies(9, "a"));

    assertThatThrownBy(() -> AlcoholLabelCandidateQuery.of(List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AlcoholLabelCandidateQuery.of(nine))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(AlcoholLabelCandidateQuery.of(nine.subList(0, 8)).terms()).hasSize(8);
  }

  @Test
  @DisplayName("빈 검색어나 1보다 작은 숙성 연수는 조회 조건을 만들 수 없다")
  void 빈_검색어와_잘못된_숙성_연수를_거부한다() {
    assertThatThrownBy(() -> AlcoholLabelCandidateQuery.of(List.of("Glen", " ")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AlcoholLabelCandidateQuery(List.of("Glen"), 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static final class RecordingRepository implements AlcoholLabelCandidateRepository {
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
