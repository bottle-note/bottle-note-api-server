package app.bottlenote.alcohols.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.alcohols.fixture.FakeAlcoholLabelCandidateFacade;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] [fixture] FakeAlcoholLabelCandidateFacade")
class FakeAlcoholLabelCandidateFacadeTest {

  private final FakeAlcoholLabelCandidateFacade fake = new FakeAlcoholLabelCandidateFacade();

  @Test
  @DisplayName("같은 조회 조건에는 준비한 후보를, 준비하지 않은 조건에는 빈 목록을 돌려주고 받은 조건을 기록한다")
  void 조회_조건별로_준비한_후보를_돌려줄_수_있다() {
    AlcoholLabelCandidateItem item =
        new AlcoholLabelCandidateItem(1L, "글렌피딕 12년", "Glenfiddich 12", "12", null);
    fake.respond(new AlcoholLabelSearchInfo(List.of("Glenfiddich"), 12), List.of(item));

    List<AlcoholLabelCandidateItem> matched =
        fake.findLabelCandidates(new AlcoholLabelSearchInfo(List.of("Glenfiddich"), 12));
    List<AlcoholLabelCandidateItem> unmatched =
        fake.findLabelCandidates(AlcoholLabelSearchInfo.of(List.of("Glenfiddich")));

    assertThat(matched).containsExactly(item);
    assertThat(unmatched).isEmpty();
    assertThat(fake.queries())
        .containsExactly(
            new AlcoholLabelSearchInfo(List.of("Glenfiddich"), 12),
            AlcoholLabelSearchInfo.of(List.of("Glenfiddich")));
  }
}
