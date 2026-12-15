package app.bottlenote.alcohols.integration;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.IntegrationTestSupport;
import app.bottlenote.alcohols.domain.Alcohol;
import app.bottlenote.alcohols.facade.AlcoholLabelCandidateFacade;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateQuery;
import app.bottlenote.alcohols.fixture.AlcoholTestFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 라벨 후보 조회가 vision 파일럿 ProductLookupService의 SQL과 같은 행을 돌려주는지 같은 데이터로 비교한다. */
@Tag("integration")
@DisplayName("[integration] 라벨 후보 조회 계약")
class AlcoholLabelCandidateIntegrationTest extends IntegrationTestSupport {
  // 파일럿 원본 SQL을 그대로 옮긴 비교 기준
  private static final String PILOT_AGE_PREDICATE =
      " AND (TRIM(age) IN (?, ?) OR age IS NULL OR TRIM(age) NOT REGEXP '^(0?[1-9]|[1-9][0-9])$')";

  @Autowired private AlcoholLabelCandidateFacade facade;
  @Autowired private AlcoholTestFactory alcoholTestFactory;
  @Autowired private JdbcTemplate jdbcTemplate;

  private Alcohol glenfiddich12;
  private Alcohol glenfiddichPadded;
  private Alcohol glenfiddich18;
  private Alcohol korOnlyNoAge;
  private Alcohol nas;
  private Alcohol threeDigitAge;
  private Alcohol deleted;
  private Alcohol unrelated;

  @BeforeEach
  void setUp() {
    glenfiddich12 = persist("글렌피딕 12년", "Glenfiddich 12 Year Old", "12");
    glenfiddichPadded = persist("글렌피딕 셀렉트", "Glenfiddich Select Cask", " 012 ");
    glenfiddich18 = persist("글렌피딕 18년", "Glenfiddich 18 Year Old", "18");
    korOnlyNoAge = persist("글렌피딕 그랑 크루", "Grand Cru", null);
    nas = persist("맥캘란 셰리 오크", "Macallan Sherry Oak", "NAS");
    threeDigitAge = persist("맥캘란 100", "Macallan Centenary", "100");
    deleted = persist("글렌피딕 15년", "Glenfiddich 15 Year Old", "15");
    jdbcTemplate.update("UPDATE alcohols SET deleted_at = NOW() WHERE id = ?", deleted.getId());
    unrelated = persist("라프로익 10년", "Laphroaig 10", "10");
  }

  @Test
  @DisplayName("검색어 중 하나라도 영문명이나 한글명에 포함되면 후보이고 삭제된 위스키는 제외한다")
  void 이름_부분_일치로_후보를_조회할_수_있다() {
    List<AlcoholLabelCandidateItem> result =
        facade.findLabelCandidates(AlcoholLabelCandidateQuery.of(List.of("glenfiddich", "그랑")));

    assertThat(result)
        .extracting(AlcoholLabelCandidateItem::alcoholId)
        .containsExactlyInAnyOrder(
            glenfiddich12.getId(),
            glenfiddichPadded.getId(),
            glenfiddich18.getId(),
            korOnlyNoAge.getId());
    AlcoholLabelCandidateItem first =
        result.stream()
            .filter(item -> item.alcoholId().equals(glenfiddich12.getId()))
            .findFirst()
            .orElseThrow();
    assertThat(first.korName()).isEqualTo("글렌피딕 12년");
    assertThat(first.engName()).isEqualTo("Glenfiddich 12 Year Old");
    assertThat(first.age()).isEqualTo("12");
    assertThat(first.cask()).isEqualTo("American Oak");
  }

  @Test
  @DisplayName("숙성 연수를 주면 연수가 같거나 비었거나 1~99 숫자가 아닌 후보만 남긴다")
  void 숙성_연수로_후보를_거를_수_있다() {
    List<AlcoholLabelCandidateItem> result =
        facade.findLabelCandidates(
            new AlcoholLabelCandidateQuery(List.of("Glenfiddich", "맥캘란", "그랑"), 12));

    assertThat(result)
        .extracting(AlcoholLabelCandidateItem::alcoholId)
        .containsExactlyInAnyOrder(
            glenfiddich12.getId(),
            glenfiddichPadded.getId(),
            korOnlyNoAge.getId(),
            nas.getId(),
            threeDigitAge.getId());
  }

  @Test
  @DisplayName("같은 데이터에서 파일럿 원본 SQL과 같은 행을 돌려준다")
  void 파일럿_SQL과_같은_결과를_낸다() {
    persist("아드벡 5년", "Ardbeg 5", "05");
    persist("아드벡 위 비스티", "Ardbeg Wee Beastie", "5");

    List<AlcoholLabelCandidateQuery> queries =
        List.of(
            AlcoholLabelCandidateQuery.of(List.of("Glenfiddich")),
            AlcoholLabelCandidateQuery.of(List.of("glen", "MACALLAN", "라프로익")),
            new AlcoholLabelCandidateQuery(List.of("Glenfiddich", "맥캘란", "그랑"), 12),
            new AlcoholLabelCandidateQuery(List.of("Ardbeg", "Laphroaig"), 5),
            new AlcoholLabelCandidateQuery(List.of("Laphroaig"), 10),
            new AlcoholLabelCandidateQuery(List.of("Year Old"), 18),
            AlcoholLabelCandidateQuery.of(List.of("100%_not_found")),
            AlcoholLabelCandidateQuery.of(Collections.nCopies(8, "a")));

    for (AlcoholLabelCandidateQuery query : queries) {
      List<Long> actual =
          facade.findLabelCandidates(query).stream()
              .map(AlcoholLabelCandidateItem::alcoholId)
              .sorted()
              .toList();
      assertThat(actual).as(query.toString()).isEqualTo(pilotIds(query));
    }
    assertThat(unrelated.getId()).isNotNull();
  }

  private List<Long> pilotIds(AlcoholLabelCandidateQuery query) {
    List<String> terms = query.terms();
    String predicates =
        String.join(
            " OR ",
            Collections.nCopies(
                terms.size(), "(LOCATE(?, eng_name) > 0 OR LOCATE(?, kor_name) > 0)"));
    String sql = "SELECT id FROM alcohols WHERE deleted_at IS NULL AND (" + predicates + ")";
    List<Object> params = new ArrayList<>();
    terms.forEach(
        term -> {
          params.add(term);
          params.add(term);
        });
    if (query.ageYears() != null) {
      sql += PILOT_AGE_PREDICATE;
      String age = query.ageYears().toString();
      params.add(age);
      params.add(age.length() == 1 ? "0" + age : age);
    }
    return jdbcTemplate.queryForList(sql + " ORDER BY id", Long.class, params.toArray());
  }

  private Alcohol persist(String korName, String engName, String age) {
    return alcoholTestFactory.persistAlcohol(
        Alcohol.builder().korName(korName).engName(engName).age(age).cask("American Oak"));
  }
}
