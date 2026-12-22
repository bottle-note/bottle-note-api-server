package app.bottlenote.alcohols.integration;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.IntegrationTestSupport;
import app.bottlenote.alcohols.constant.AlcoholType;
import app.bottlenote.alcohols.domain.Alcohol;
import app.bottlenote.alcohols.facade.AlcoholLabelCandidateFacade;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.alcohols.fixture.AlcoholTestFactory;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 라벨 후보 조회의 회귀 테스트. 실제 DB에 넣은 행에 대해 기대하는 alcoholId 목록과 비교한다. */
@Tag("integration")
@DisplayName("[integration] 라벨 후보 조회 계약")
class AlcoholLabelCandidateIntegrationTest extends IntegrationTestSupport {

  @Autowired private AlcoholLabelCandidateFacade facade;
  @Autowired private AlcoholTestFactory alcoholTestFactory;
  @Autowired private JdbcTemplate jdbcTemplate;

  private Alcohol glenfiddich12;
  private Alcohol glenfiddich18;
  private Alcohol korNameOnly;
  private Alcohol ardbegOneDigit;
  private Alcohol ardbegZeroPadded;
  private Alcohol ardbegNonNumeric;
  private Alcohol ardbegNullAge;
  private Alcohol laphroaig10;
  private Alcohol botanistGin;

  @BeforeEach
  void setUp() {
    glenfiddich12 = persist("글렌피딕 12년", "Glenfiddich 12 Year Old", "12");
    glenfiddich18 = persist("글렌피딕 18년", "Glenfiddich 18 Year Old", "18");
    korNameOnly = persist("글렌피딕 그랑 크루", "Grand Cru", "23");
    ardbegOneDigit = persist("아드벡 5년", "Ardbeg 5 Year Old", "5");
    ardbegZeroPadded = persist("아드벡 위 비스티", "Ardbeg Wee Beastie", "05");
    ardbegNonNumeric = persist("아드벡 언 오", "Ardbeg An Oa", "NAS");
    ardbegNullAge = persist("아드벡 우거다일", "Ardbeg Uigeadail", null);
    laphroaig10 = persist("라프로익 10년", "Laphroaig 10", "10");
    botanistGin =
        alcoholTestFactory.persistAlcohol(
            Alcohol.builder()
                .korName("더 보타니스트 아일라 드라이 진")
                .engName("The Botanist Islay Dry Gin")
                .type(AlcoholType.GIN));
    Alcohol deleted = persist("글렌피딕 15년", "Glenfiddich 15 Year Old", "15");
    jdbcTemplate.update("UPDATE alcohols SET deleted_at = NOW() WHERE id = ?", deleted.getId());
  }

  @Test
  @DisplayName("영문명에 검색어가 포함된 후보를 조회하고 삭제된 행은 제외한다")
  void 영문명_부분_일치로_후보를_조회할_수_있다() {
    assertThat(ids(AlcoholLabelSearchInfo.of(List.of("glenfiddich"))))
        .containsExactlyInAnyOrder(glenfiddich12.getId(), glenfiddich18.getId());
  }

  @Test
  @DisplayName("한글명에만 검색어가 포함된 행도 후보에 포함한다")
  void 한글명만_일치하는_후보를_조회할_수_있다() {
    assertThat(ids(AlcoholLabelSearchInfo.of(List.of("글렌피딕"))))
        .containsExactlyInAnyOrder(
            glenfiddich12.getId(), glenfiddich18.getId(), korNameOnly.getId());
  }

  @Test
  @DisplayName("숙성 연수가 한 자리면 그대로 쓴 값과 0을 붙인 값, 비숫자, null인 행을 후보로 남긴다")
  void 한_자리_숙성_연수로_후보를_거를_수_있다() {
    assertThat(ids(new AlcoholLabelSearchInfo(List.of("Ardbeg"), 5)))
        .containsExactlyInAnyOrder(
            ardbegOneDigit.getId(),
            ardbegZeroPadded.getId(),
            ardbegNonNumeric.getId(),
            ardbegNullAge.getId());
  }

  @Test
  @DisplayName("숙성 연수가 다르면 숫자 연수가 다른 행을 제외하고 비숫자와 null인 행은 남긴다")
  void 다른_숙성_연수의_후보를_제외할_수_있다() {
    assertThat(ids(new AlcoholLabelSearchInfo(List.of("Ardbeg", "Laphroaig"), 10)))
        .containsExactlyInAnyOrder(
            ardbegNonNumeric.getId(), ardbegNullAge.getId(), laphroaig10.getId());
    assertThat(ids(new AlcoholLabelSearchInfo(List.of("글렌피딕"), 12)))
        .containsExactly(glenfiddich12.getId());
  }

  @Test
  @DisplayName("위스키가 아닌 주종도 이름이 일치하면 후보에 포함한다")
  void 위스키가_아닌_주류도_후보로_조회할_수_있다() {
    assertThat(alcoholType(botanistGin)).isEqualTo(AlcoholType.GIN.name());

    assertThat(ids(AlcoholLabelSearchInfo.of(List.of("Islay", "아드벡 5년"))))
        .containsExactlyInAnyOrder(botanistGin.getId(), ardbegOneDigit.getId());
  }

  @Test
  @DisplayName("후보에는 ID, 한글명, 영문명, 숙성 연수, 캐스크와 이미지를 저장된 값 그대로 담는다")
  void 후보_요약을_저장된_값으로_돌려준다() {
    List<AlcoholLabelCandidateItem> result =
        facade.findLabelCandidates(new AlcoholLabelSearchInfo(List.of("Glenfiddich 12"), 12));

    assertThat(result)
        .containsExactly(
            new AlcoholLabelCandidateItem(
                glenfiddich12.getId(),
                "글렌피딕 12년",
                "Glenfiddich 12 Year Old",
                "12",
                "American Oak",
                glenfiddich12.getImageUrl()));
  }

  private List<Long> ids(AlcoholLabelSearchInfo query) {
    return facade.findLabelCandidates(query).stream()
        .map(AlcoholLabelCandidateItem::alcoholId)
        .toList();
  }

  private String alcoholType(Alcohol alcohol) {
    return jdbcTemplate.queryForObject(
        "SELECT type FROM alcohols WHERE id = ?", String.class, alcohol.getId());
  }

  private Alcohol persist(String korName, String engName, String age) {
    return alcoholTestFactory.persistAlcohol(
        Alcohol.builder().korName(korName).engName(engName).age(age).cask("American Oak"));
  }
}
