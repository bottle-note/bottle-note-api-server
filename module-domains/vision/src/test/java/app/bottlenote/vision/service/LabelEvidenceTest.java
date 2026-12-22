package app.bottlenote.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import app.bottlenote.vision.domain.BottleLabel;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@Tag("unit")
@DisplayName("[unit] [service] 라벨 숙성 연수")
class LabelEvidenceTest {

  @ParameterizedTest(name = "{0}")
  @MethodSource("ageCases")
  @DisplayName("화면에 표시할 숙성 연수는 검색에 쓰는 숙성 연수와 같다")
  void findAgeYears(String scenario, BottleLabel label, Integer expectedAgeYears) {
    assertThat(LabelEvidence.ageYears(label)).isEqualTo(expectedAgeYears);
    assertThat(LabelEvidence.search(label).ageYears()).isEqualTo(expectedAgeYears);
  }

  private static Stream<Arguments> ageCases() {
    return Stream.of(
        arguments("한글 제품명", label("GlenAllachie", "글렌알라키 8년", "", null, null), 8),
        arguments("같은 연수의 다른 표기", label("GlenAllachie 08YO", "", "AGED 8 YEARS", null, null), 8),
        arguments("캐스크 문구", label("GlenAllachie", "", "", "CASK #17 AGED 8 YEARS", null), 8),
        arguments("에디션 문구", label("GlenAllachie", "", "", null, "AGED 8 YEARS"), 8),
        arguments("서로 다른 연수", label("GlenAllachie 8yo", "", "", null, "AGED 12 YEARS"), null),
        arguments("0년", label("GlenAllachie", "", "AGED 00 YEARS", null, null), null),
        arguments(
            "빈티지와 캐스크 번호", label("GlenAllachie", "", "VINTAGE 2008", "CASK #17", null), null));
  }

  private static BottleLabel label(
      String englishName,
      String koreanName,
      String visibleText,
      String caskText,
      String editionText) {
    return new BottleLabel(
        true, true, englishName, koreanName, visibleText, caskText, editionText, null);
  }
}
