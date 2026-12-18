package app.bottlenote.vision.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.LabelSearch;
import app.bottlenote.vision.domain.ProductMatch;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** 파일럿 ProductLookupServiceTest의 단서 추출과 점수화 케이스를 기대값 그대로 옮겼다. */
@Tag("unit")
@DisplayName("[unit] [service] 라벨 단서 추출과 점수화")
class ProductMatcherTest {

  private final List<CandidateAlcohol> catalog =
      List.of(
          alcohol(247, "Glenfiddich 12yo (Old Packaging)", "글렌피딕 12년 (구형)", "12"),
          alcohol(8840, "Glenfiddich 12yo", "글렌피딕 12년", "12"),
          alcohol(5527, "Glenfiddich 12yo Triple Oak", "글렌피딕 12년 트리플 오크", "12"));

  @Test
  @DisplayName("라벨에 제품명이 모두 있으면 제품을 확정한다")
  void 라벨에_제품명이_모두_있으면_제품을_확정한다() {
    ProductMatch lookup =
        ProductMatcher.rank(
            LabelEvidence.search(label("GLENFIDDICH 12 YEAR OLD TRIPLE OAK", "", "")), catalog);

    assertThat(lookup.automatic()).isTrue();
    assertThat(lookup.products())
        .containsExactly(alcohol(5527, "Glenfiddich 12yo Triple Oak", "글렌피딕 12년 트리플 오크", "12"));
  }

  @Test
  @DisplayName("글렌피딕 12년만 읽으면 확정하지 않고 후보를 표시한다")
  void 글렌피딕_십이년만_읽으면_후보를_표시한다() {
    ProductMatch lookup =
        ProductMatcher.rank(
            LabelEvidence.search(label("GLENFIDDICH 12 YEAR OLD", "", "")), catalog);

    assertThat(lookup.automatic()).isFalse();
    assertThat(lookup.products()).hasSize(3);
  }

  @Test
  @DisplayName("숫자만 있거나 카탈로그와 다른 글자만 읽으면 후보를 돌려주지 않는다")
  void 숫자만_있거나_카탈로그와_다른_글자는_결과를_반환하지_않는다() {
    for (String text : List.of("12 40%", "QZXJZQZ")) {
      ProductMatch lookup = ProductMatcher.rank(LabelEvidence.search(label(text, "", "")), catalog);

      assertThat(lookup.automatic()).isFalse();
      assertThat(lookup.products()).isEmpty();
    }
  }

  @Test
  @DisplayName("한 자리 숙성 연수로 제품을 좁히고 라벨 설명은 검색어에서 뺀다")
  void 한_자리_숙성_연수로_제품을_좁히고_라벨_설명은_검색_조건에서_제외한다() {
    List<CandidateAlcohol> products =
        List.of(
            alcohol(272, "Glenallachie 30yo", "글렌알라키 30년", "30"),
            alcohol(279, "GlenAllachie 8yo", "글렌알라키 8년", "8"),
            alcohol(449, "Aberlour 12yo Non Chill Filtered", "아벨라워 12년 논칠 필터드", "12"),
            alcohol(
                5424, "GlenAllachie 8yo Scottish Virgin Oak Finish", "글렌알라키 8년 스코티쉬 버진 오크", "8"));
    LabelSearch search =
        LabelEvidence.search(
            label(
                "The GlenAllachie 8-Year-Old",
                "글렌알라키 8년",
                "THE GLENALLACHIE; AGED 8 YEARS; NON CHILL FILTERED; 46% alc/vol"));

    assertThat(search.ageYears()).isEqualTo(8);
    assertThat(search.queryTerms()).containsExactly("glenallachie", "글렌알라키");
    assertThat(ProductMatcher.rank(search, products).products())
        .containsExactly(alcohol(279, "GlenAllachie 8yo", "글렌알라키 8년", "8"));
  }

  @Test
  @DisplayName("이름과 연수가 같아도 캐스크로 제품을 구분한다")
  void 이름과_연수가_같아도_캐스크로_제품을_구분한다() {
    CandidateAlcohol px = new CandidateAlcohol(1, "GlenAllachie 8yo", "글렌알라키 8년", "8", "PX Sherry");
    CandidateAlcohol oloroso =
        new CandidateAlcohol(2, "GlenAllachie 8yo", "글렌알라키 8년", "8", "Oloroso Sherry");
    LabelSearch search =
        LabelEvidence.search(
            new BottleLabel(
                true,
                true,
                "GlenAllachie 8yo",
                "",
                "AGED 8 YEARS · OLOROSO SHERRY CASK",
                "Oloroso Sherry Cask",
                "",
                ""));

    ProductMatch result = ProductMatcher.rank(search, List.of(px, oloroso));

    assertThat(result.automatic()).isTrue();
    assertThat(result.products()).containsExactly(oloroso);
    assertThat(ProductMatcher.rank(search, List.of(px)).automatic()).isFalse();
  }

  @Test
  @DisplayName("판독한 새 에디션 이름으로 일반판과 한정판을 구분한다")
  void 판독한_새_에디션_이름으로_일반판과_한정판을_구분한다() {
    CandidateAlcohol standard = alcohol(1, "GlenAllachie 8yo", "글렌알라키 8년", "8");
    CandidateAlcohol special =
        alcohol(2, "GlenAllachie 8yo Echoes of Alba", "글렌알라키 8년 에코즈 오브 알바", "8");
    LabelSearch search =
        LabelEvidence.search(
            new BottleLabel(
                true, true, "GlenAllachie 8yo", "", "ECHOES OF ALBA", "", "Echoes of Alba", ""));

    ProductMatch result = ProductMatcher.rank(search, List.of(standard, special));
    assertThat(result.automatic()).isTrue();
    assertThat(result.products()).containsExactly(special);
    assertThat(ProductMatcher.rank(search, List.of(standard)).automatic()).isFalse();

    LabelSearch rawOnly = LabelEvidence.search(label("GlenAllachie 8yo", "", "ECHOES OF ALBA"));
    ProductMatch candidates = ProductMatcher.rank(rawOnly, List.of(standard, special));
    assertThat(candidates.automatic()).isFalse();
    assertThat(candidates.products().getFirst()).isEqualTo(special);
  }

  @Test
  @DisplayName("빈티지를 숙성 연수, 병입 연도와 구분한다")
  void 빈티지를_숙성_연수와_병입_연도와_구분한다() {
    CandidateAlcohol bottled = alcohol(1, "GlenAllachie 8yo Bottled 2008", "글렌알라키 8년", "8");
    CandidateAlcohol vintage =
        alcohol(2, "GlenAllachie 8yo Distilled 2008", "글렌알라키 8년 2008년 증류", "8");
    LabelSearch search =
        LabelEvidence.search(
            new BottleLabel(
                true,
                true,
                "GlenAllachie 8yo",
                "",
                "DISTILLED 2008 · BOTTLED 2016",
                "",
                "",
                "2008"));

    assertThat(search.ageYears()).isEqualTo(8);
    assertThat(search.evidence().vintageYear()).isEqualTo(2008);
    ProductMatch result = ProductMatcher.rank(search, List.of(bottled, vintage));
    assertThat(result.automatic()).isTrue();
    assertThat(result.products()).containsExactly(vintage);
    assertThat(ProductMatcher.rank(search, List.of(bottled)).automatic()).isFalse();

    LabelSearch conflicting =
        LabelEvidence.search(
            new BottleLabel(true, true, "GlenAllachie 8yo", "", "VINTAGE 2007", "", "", "2008"));
    assertThat(ProductMatcher.rank(conflicting, List.of(vintage)).automatic()).isFalse();
    assertThat(
            LabelEvidence.search(label("GlenAllachie 8yo", "", "ESTD 2008 · BOTTLED 2016"))
                .evidence()
                .vintageYear())
        .isNull();
  }

  @Test
  @DisplayName("캐스크 표기가 다른 같은 연산을 구분한다")
  void 캐스크_표기가_다른_같은_연산을_구분한다() {
    List<CandidateAlcohol> products =
        List.of(
            alcohol(279, "GlenAllachie 8yo", "글렌알라키 8년", "8"),
            alcohol(600, "GlenAllachie 8yo Oloroso Sherry Cask", "글렌알라키 8년 올로로소 셰리 캐스크", "8"),
            alcohol(601, "GlenAllachie 8yo Pedro Ximénez Sherry Cask", "글렌알라키 8년 PX 쉐리 캐스크", "8"));

    ProductMatch match =
        ProductMatcher.rank(
            LabelEvidence.search(
                label("GLENALLACHIE 8YO PX SHERRY CASK", "글렌알라키 8년 PX 셰리 캐스크", "")),
            products);

    assertThat(match.automatic()).isTrue();
    assertThat(match.products().getFirst().alcoholId()).isEqualTo(601);
  }

  @Test
  @DisplayName("도수, 배치, 빈티지 숫자나 서로 다른 연산이 있으면 숙성 연수로 확정하지 않는다")
  void 도수와_배치와_빈티지와_충돌하는_연산은_숙성_연수로_확정하지_않는다() {
    for (String visible :
        List.of("BATCH 8; 46% ALC/VOL; DISTILLED 2012", "AGED 8 YEARS; AGED 12 YEARS")) {
      LabelSearch search = LabelEvidence.search(label("Glenfiddich", "", visible));

      assertThat(search.ageYears()).isNull();
      assertThat(ProductMatcher.rank(search, catalog).automatic()).isFalse();
    }
  }

  @Test
  @DisplayName("원문에만 피니시가 있으면 일반판을 확정하지 않고 피니시 후보를 앞에 둔다")
  void 원문에만_피니시가_있으면_일반판을_확정하지_않고_피니시_후보를_앞에_둔다() {
    List<CandidateAlcohol> products =
        List.of(
            alcohol(279, "GlenAllachie 8yo", "글렌알라키 8년", "8"),
            alcohol(
                5424,
                "GlenAllachie 8yo Scottish Virgin Oak Finish",
                "글렌알라키 8년 스코티쉬 버진 오크 피니시",
                "8"));
    LabelSearch search =
        LabelEvidence.search(
            label(
                "The GlenAllachie 8 Year Old",
                "글렌알라키 8년",
                "AGED 8 YEARS; SCOTTISH VIRGIN OAK FINISH"));

    ProductMatch result = ProductMatcher.rank(search, products);

    assertThat(result.automatic()).isFalse();
    assertThat(result.products().getFirst().alcoholId()).isEqualTo(5424);
  }

  @Test
  @DisplayName("제품명에 캐스크 표기만 있으면 원문에서 검색어를 찾는다")
  void 제품명에_캐스크_표기만_있으면_원문에서_검색어를_찾는다() {
    LabelSearch search =
        LabelEvidence.search(label("Sherry Cask", "", "GLENALLACHIE; AGED 8 YEARS"));
    CandidateAlcohol product = alcohol(279, "GlenAllachie 8yo", "글렌알라키 8년", "8");

    ProductMatch result = ProductMatcher.rank(search, List.of(product));

    assertThat(search.queryTerms()).containsExactly("glenallachie");
    assertThat(result.automatic()).isFalse();
    assertThat(result.products()).containsExactly(product);
    assertThat(LabelEvidence.search(label("Isle of Jura", "", "")).queryTerms())
        .containsExactly("isle", "jura");
  }

  @Test
  @DisplayName("카탈로그에 없는 피니시나 한영 제품명 충돌이 있으면 확정하지 않는다")
  void 카탈로그에_없는_피니시나_한영_제품명_충돌이_있으면_확정하지_않는다() {
    List<CandidateAlcohol> products =
        List.of(
            alcohol(279, "GlenAllachie 8yo", "글렌알라키 8년", "8"),
            alcohol(1, "Macallan 8yo Sherry Cask", "맥캘란 8년 셰리 캐스크", "8"));
    for (BottleLabel input :
        List.of(
            label("GlenAllachie 8yo Madeira Finish", "", ""),
            label("GlenAllachie 8yo", "", "MATURED IN A SAUTERNES CASK"),
            label("GlenAllachie 8yo", "맥캘란 8년 셰리 캐스크", ""))) {
      ProductMatch result = ProductMatcher.rank(LabelEvidence.search(input), products);

      assertThat(result.automatic()).isFalse();
      assertThat(result.products()).isNotEmpty();
    }
  }

  @Test
  @DisplayName("배치와 캐스크 번호를 항목별로 비교한다")
  void 배치와_캐스크_번호를_항목별로_비교한다() {
    CandidateAlcohol exact =
        alcohol(2, "GlenAllachie 8yo Batch 2 Cask 17", "글렌알라키 8년 배치 2 캐스크 17", "8");
    CandidateAlcohol swapped =
        alcohol(1, "GlenAllachie 8yo Batch 17 Cask 2", "글렌알라키 8년 배치 17 캐스크 2", "8");
    LabelSearch search =
        LabelEvidence.search(label("GlenAllachie 8yo Batch No. 02 Cask #17", "", ""));

    assertThat(search.evidence().batchNumber()).isEqualTo("2");
    assertThat(search.evidence().caskNumber()).isEqualTo("17");
    assertThat(ProductMatcher.rank(search, List.of(swapped)).products()).isEmpty();
    ProductMatch result = ProductMatcher.rank(search, List.of(swapped, exact));
    assertThat(result.automatic()).isTrue();
    assertThat(result.products()).containsExactly(exact);
  }

  @Test
  @DisplayName("연수가 충돌하거나 다르면 관련 제품을 확정하지 않고 후보로 남긴다")
  void 연수가_충돌하거나_다르면_관련_제품을_후보로_남긴다() {
    LabelSearch conflicting =
        LabelEvidence.search(label("GlenAllachie 8yo", "", " ".repeat(480) + "AGED 12 YEARS"));
    CandidateAlcohol noAge = alcohol(279, "GlenAllachie", "글렌알라키", null);
    assertThat(conflicting.ageYears()).isNull();
    assertThat(conflicting.evidence().conflicting()).isTrue();
    assertThat(ProductMatcher.rank(conflicting, List.of(noAge)).automatic()).isFalse();

    CandidateAlcohol aged = alcohol(272, "GlenAllachie 30yo", "글렌알라키 30년", null);
    for (String name : List.of("GlenAllachie", "GlenAllachie 8yo")) {
      ProductMatch result =
          ProductMatcher.rank(LabelEvidence.search(label(name, "", "")), List.of(aged));

      assertThat(result.automatic()).isFalse();
      assertThat(result.products()).containsExactly(aged);
    }
    assertThat(
            ProductMatcher.rank(
                    LabelEvidence.search(label("GlenAllachie 30yo", "", "")), List.of(aged))
                .automatic())
        .isTrue();
  }

  @Test
  @DisplayName("이전 형식으로 저장한 검색 조건도 읽는다")
  void 기존_히스토리의_검색_조건을_읽을_수_있다() throws Exception {
    ObjectMapper mapper = new ObjectMapper();

    LabelSearch original =
        mapper.readValue(
            """
            {"query":"GlenAllachie 8yo","normalizedTerms":["glenallachie"],"queryTerms":["glenallachie"]}
            """,
            LabelSearch.class);
    LabelSearch withAge =
        mapper.readValue(
            """
            {"query":"GlenAllachie 8yo","normalizedTerms":["glenallachie"],"queryTerms":["glenallachie"],
            "nameTerms":["glenallachie"],"ageYears":8}
            """,
            LabelSearch.class);

    assertThat(original.queryTerms()).containsExactly("glenallachie");
    assertThat(withAge.ageYears()).isEqualTo(8);
    assertThat(original.evidence()).isNull();
    assertThat(withAge.evidence()).isNull();
  }

  @Test
  @DisplayName("한글 이름에 싱글 몰트 스카치 위스키가 붙어도 제품명이 같은 술을 먼저 돌려준다")
  void 한글_일반_단어가_겹치는_다른_술보다_제품명이_같은_술을_먼저_돌려준다() {
    CandidateAlcohol talisker = alcohol(6273, "Talisker 10yo", "탈리스커 10년", "10");
    List<CandidateAlcohol> products =
        List.of(
            alcohol(57, "Slyrs Single Malt Whisky", "슬리어스 싱글 몰트 위스키", null),
            alcohol(92, "Nikka Coffey Malt Whisky", "니카 코페이 싱글 몰트 위스키", null),
            talisker);

    for (String korean : List.of("탈리스커 10년 싱글 몰트 스카치 위스키", "탈리스커 10년 싱글몰트 위스키")) {
      LabelSearch search =
          LabelEvidence.search(label("Talisker 10 Year Old Single Malt Scotch Whisky", korean, ""));

      assertThat(search.queryTerms()).containsExactly("talisker", "탈리스커");
      ProductMatch result = ProductMatcher.rank(search, products);
      assertThat(result.automatic()).isTrue();
      assertThat(result.products()).containsExactly(talisker);
    }
  }

  @Test
  @DisplayName("라벨에 숙성 연수가 있으면 연수가 같은 술을 연수 표기가 없는 형제 제품보다 먼저 확정한다")
  void 라벨의_숙성_연수와_같은_술을_연수_없는_형제_제품보다_먼저_확정한다() {
    CandidateAlcohol ten = alcohol(6273, "Talisker 10yo", "탈리스커 10년", "10");
    CandidateAlcohol skye = alcohol(371, "Talisker Skye", "탈리스커 스카이", null);
    List<CandidateAlcohol> products =
        List.of(
            skye,
            ten,
            alcohol(370, "Talisker Storm", "탈리스커 스톰", null),
            alcohol(37, "Talisker Port Ruighe", "탈리스커 포트 리", null));
    LabelSearch search =
        LabelEvidence.search(
            label(
                "Talisker 10 Year Old Single Malt Scotch Whisky",
                "탈리스커 10년",
                "THE ISLE OF SKYE; ESTD 1830; TALISKER; SINGLE MALT SCOTCH WHISKY; AGED 10 YEARS"));

    ProductMatch result = ProductMatcher.rank(search, products);

    assertThat(result.automatic()).isTrue();
    assertThat(result.products()).containsExactly(ten);
  }

  @Test
  @DisplayName("라벨에 연수 없이 형제 제품 이름이 있으면 그 제품을 먼저 둔다")
  void 라벨에_연수_없이_형제_제품_이름이_있으면_그_제품을_먼저_둔다() {
    CandidateAlcohol ten = alcohol(6273, "Talisker 10yo", "탈리스커 10년", "10");
    CandidateAlcohol skye = alcohol(371, "Talisker Skye", "탈리스커 스카이", null);

    ProductMatch result =
        ProductMatcher.rank(
            LabelEvidence.search(label("Talisker Skye", "탈리스커 스카이", "TALISKER; SKYE")),
            List.of(ten, skye));

    assertThat(result.products().getFirst()).isEqualTo(skye);
  }

  @Test
  @DisplayName("판독한 영문명에 카탈로그에 없는 지역명이 붙어도 제품을 확정한다")
  void 판독한_영문명에_카탈로그에_없는_지역명이_붙어도_제품을_확정한다() {
    CandidateAlcohol sixteen = alcohol(604, "Lagavulin 16yo", "라가불린 16년", "16");
    List<CandidateAlcohol> products =
        List.of(
            sixteen,
            alcohol(605, "Lagavulin 8yo", "라가불린 8년", "8"),
            alcohol(606, "Lagavulin Distillers Edition", "라가불린 디스틸러스 에디션", null));

    for (String english :
        List.of(
            "Lagavulin 16 Year Old",
            "Lagavulin 16 Year Old Islay Single Malt Scotch Whisky",
            "Lagavulin Islay 16 Year Old")) {
      ProductMatch result =
          ProductMatcher.rank(
              LabelEvidence.search(label(english, "라가불린 16년", "LAGAVULIN; AGED 16 YEARS")),
              products);

      assertThat(result.automatic()).as(english).isTrue();
      assertThat(result.products()).as(english).containsExactly(sixteen);
    }
  }

  @Test
  @DisplayName("지역명이 브랜드인 제품은 지역명을 제품명으로 비교한다")
  void 지역명이_브랜드인_제품은_지역명을_제품명으로_비교한다() {
    CandidateAlcohol twelve = alcohol(701, "Highland Park 12yo", "하이랜드 파크 12년", "12");
    List<CandidateAlcohol> products =
        List.of(twelve, alcohol(702, "Highland Park 18yo", "하이랜드 파크 18년", "18"));

    ProductMatch result =
        ProductMatcher.rank(
            LabelEvidence.search(label("Highland Park 12 Year Old", "하이랜드 파크 12년", "")), products);

    assertThat(result.automatic()).isTrue();
    assertThat(result.products()).containsExactly(twelve);
    assertThat(
            ProductMatcher.rank(
                    LabelEvidence.search(label("Highland Park", "", "")),
                    List.of(alcohol(703, "Park Avenue Gin", "파크 애비뉴 진", null)))
                .automatic())
        .isFalse();
  }

  @Test
  @DisplayName("판독한 한글 이름의 표기가 카탈로그와 조금 달라도 영문 이름이 같으면 제품을 확정한다")
  void 판독한_한글_표기가_조금_달라도_제품을_확정한다() {
    CandidateAlcohol corryvreckan = alcohol(464, "Ardbeg Corryvreckan", "아드벡 코리브라칸", null);
    CandidateAlcohol askaig = alcohol(6060, "Port Askaig 8yo", "포트 애스케이그 8년", "8");
    CandidateAlcohol bushmills = alcohol(4833, "Bushmills 12 yo", "부쉬밀 12년(구형)", "12");

    assertThat(
            ProductMatcher.rank(
                    LabelEvidence.search(label("Ardbeg Corryvreckan", "아드벡 코리브레칸", "")),
                    List.of(corryvreckan, alcohol(465, "Ardbeg Uigeadail", "아드벡 우가달", null)))
                .products())
        .containsExactly(corryvreckan);
    assertThat(
            ProductMatcher.rank(
                    LabelEvidence.search(label("Port Askaig 8 Year Old", "포트 아스카이그 8년", "")),
                    List.of(askaig))
                .automatic())
        .isTrue();
    ProductMatch irish =
        ProductMatcher.rank(
            LabelEvidence.search(
                label("Bushmills 12 Year Old Single Malt Irish Whiskey", "부쉬밀스 12년 아이리시 위스키", "")),
            List.of(bushmills));
    assertThat(irish.automatic()).isTrue();
    assertThat(irish.products()).containsExactly(bushmills);
  }

  @Test
  @DisplayName("한글 표기가 크게 다르거나 짧은 단어면 다른 제품으로 보고 확정하지 않는다")
  void 한글_표기가_크게_다르거나_짧은_단어면_확정하지_않는다() {
    CandidateAlcohol glenlivet = alcohol(900, "Glenlivet 12yo", "글렌리벳 12년", "12");
    CandidateAlcohol peat = alcohol(901, "Lagavulin 11yo Sweet Peat", "라가불린 11년 스위트 피트", "11");

    assertThat(LabelEvidence.similarHangulWord("글렌피딕", "글렌리벳")).isFalse();
    assertThat(LabelEvidence.similarHangulWord("피트", "페트")).isFalse();
    assertThat(LabelEvidence.similarHangulWord("코리브레칸", "코리브라칸")).isTrue();
    assertThat(LabelEvidence.similarHangulWord("부쉬밀스", "부쉬밀")).isTrue();
    assertThat(
            ProductMatcher.rank(
                    LabelEvidence.search(label("Glenlivet 12 Year Old", "글렌피딕 12년", "")),
                    List.of(glenlivet))
                .automatic())
        .isFalse();
    assertThat(
            ProductMatcher.rank(
                    LabelEvidence.search(
                        label("Lagavulin 11 Year Old Sweet Peat", "라가불린 11년 스위트 페트", "")),
                    List.of(peat))
                .automatic())
        .isFalse();
  }

  static BottleLabel label(String english, String korean, String text) {
    return new BottleLabel(true, true, english, korean, text, null, null, null);
  }

  static CandidateAlcohol alcohol(long id, String english, String korean, String age) {
    return new CandidateAlcohol(id, english, korean, age, null);
  }
}
