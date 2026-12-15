package app.bottlenote.alcohols.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateQuery;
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
  @DisplayName("운영 구현과 같은 이름 부분 일치와 숙성 연수 규칙으로 후보를 거른다")
  void 운영_규칙과_같이_후보를_거를_수_있다() {
    fake.add(new AlcoholLabelCandidateItem(1L, "글렌피딕 12년", "Glenfiddich 12", "12", null));
    fake.add(new AlcoholLabelCandidateItem(2L, "글렌피딕 18년", "Glenfiddich 18", "18", null));
    fake.add(new AlcoholLabelCandidateItem(3L, "글렌피딕 셀렉트", "Glenfiddich Select", "NAS", null));
    fake.add(new AlcoholLabelCandidateItem(4L, "글렌피딕 그랑 크루", "Grand Cru", null, null));
    fake.add(new AlcoholLabelCandidateItem(5L, "라프로익 10년", "Laphroaig 10", "10", null));

    AlcoholLabelCandidateQuery query =
        new AlcoholLabelCandidateQuery(List.of("glenfiddich", "그랑"), 12);
    List<AlcoholLabelCandidateItem> result = fake.findLabelCandidates(query);

    assertThat(result).extracting(AlcoholLabelCandidateItem::alcoholId).containsExactly(1L, 3L, 4L);
    assertThat(fake.queries()).containsExactly(query);
  }
}
