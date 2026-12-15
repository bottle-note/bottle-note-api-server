package app.bottlenote.alcohols.facade.payload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] [payload] AlcoholLabelSearchInfo")
class AlcoholLabelSearchInfoTest {

  @Test
  @DisplayName("검색어가 없거나 8개를 넘으면 조회 조건을 만들 수 없다")
  void 검색어_개수가_범위를_벗어나면_거부한다() {
    List<String> nine = new ArrayList<>(Collections.nCopies(9, "a"));

    assertThatThrownBy(() -> AlcoholLabelSearchInfo.of(List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AlcoholLabelSearchInfo.of(nine))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(AlcoholLabelSearchInfo.of(nine.subList(0, 8)).terms()).hasSize(8);
  }

  @Test
  @DisplayName("빈 검색어나 1보다 작은 숙성 연수는 조회 조건을 만들 수 없다")
  void 빈_검색어와_잘못된_숙성_연수를_거부한다() {
    assertThatThrownBy(() -> AlcoholLabelSearchInfo.of(List.of("Glen", " ")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AlcoholLabelSearchInfo(List.of("Glen"), 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("조회 조건을 만든 뒤 원본 검색어 목록을 바꿔도 조건은 변하지 않는다")
  void 원본_검색어를_바꿔도_조건은_변하지_않는다() {
    List<String> terms = new ArrayList<>(List.of("Glenfiddich"));

    AlcoholLabelSearchInfo info = AlcoholLabelSearchInfo.of(terms);
    terms.add("Macallan");

    assertThat(info.terms()).containsExactly("Glenfiddich");
  }
}
