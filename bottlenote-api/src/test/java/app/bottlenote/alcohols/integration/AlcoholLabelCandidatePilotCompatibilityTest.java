package app.bottlenote.alcohols.integration;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.IntegrationTestSupport;
import app.bottlenote.alcohols.domain.Alcohol;
import app.bottlenote.alcohols.facade.AlcoholLabelCandidateFacade;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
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

/**
 * 이식 호환성 확인용 테스트. 라벨 후보 조회가 vision 파일럿 ProductLookupService의 원본 SQL과 같은 행을 돌려주는지 같은 데이터로 비교한다. 지속
 * 회귀는 {@link AlcoholLabelCandidateIntegrationTest}가 기대 ID로 검증한다.
 */
@Tag("integration")
@DisplayName("[integration] 라벨 후보 조회 파일럿 SQL 이식 호환성")
class AlcoholLabelCandidatePilotCompatibilityTest extends IntegrationTestSupport {
  // 파일럿 원본 SQL을 그대로 옮긴 비교 기준
  private static final String PILOT_AGE_PREDICATE =
      " AND (TRIM(age) IN (?, ?) OR age IS NULL OR TRIM(age) NOT REGEXP '^(0?[1-9]|[1-9][0-9])$')";

  @Autowired private AlcoholLabelCandidateFacade facade;
  @Autowired private AlcoholTestFactory alcoholTestFactory;
  @Autowired private JdbcTemplate jdbcTemplate;

  @BeforeEach
  void setUp() {
    persist("글렌피딕 12년", "Glenfiddich 12 Year Old", "12");
    persist("글렌피딕 셀렉트", "Glenfiddich Select Cask", " 012 ");
    persist("글렌피딕 18년", "Glenfiddich 18 Year Old", "18");
    persist("글렌피딕 그랑 크루", "Grand Cru", null);
    persist("맥캘란 셰리 오크", "Macallan Sherry Oak", "NAS");
    persist("맥캘란 100", "Macallan Centenary", "100");
    Alcohol deleted = persist("글렌피딕 15년", "Glenfiddich 15 Year Old", "15");
    jdbcTemplate.update("UPDATE alcohols SET deleted_at = NOW() WHERE id = ?", deleted.getId());
    persist("라프로익 10년", "Laphroaig 10", "10");
  }

  @Test
  @DisplayName("이식 호환성: 같은 데이터에서 파일럿 원본 SQL과 같은 행을 돌려준다")
  void 이식_호환성_파일럿_SQL과_같은_결과를_낸다() {
    persist("아드벡 5년", "Ardbeg 5", "05");
    persist("아드벡 위 비스티", "Ardbeg Wee Beastie", "5");

    List<AlcoholLabelSearchInfo> queries =
        List.of(
            AlcoholLabelSearchInfo.of(List.of("Glenfiddich")),
            AlcoholLabelSearchInfo.of(List.of("glen", "MACALLAN", "라프로익")),
            new AlcoholLabelSearchInfo(List.of("Glenfiddich", "맥캘란", "그랑"), 12),
            new AlcoholLabelSearchInfo(List.of("Ardbeg", "Laphroaig"), 5),
            new AlcoholLabelSearchInfo(List.of("Laphroaig"), 10),
            new AlcoholLabelSearchInfo(List.of("Year Old"), 18),
            AlcoholLabelSearchInfo.of(List.of("100%_not_found")),
            AlcoholLabelSearchInfo.of(Collections.nCopies(8, "a")));

    for (AlcoholLabelSearchInfo query : queries) {
      List<Long> actual =
          facade.findLabelCandidates(query).stream()
              .map(AlcoholLabelCandidateItem::alcoholId)
              .sorted()
              .toList();
      assertThat(actual).as(query.toString()).isEqualTo(pilotIds(query));
    }
  }

  private List<Long> pilotIds(AlcoholLabelSearchInfo query) {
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
