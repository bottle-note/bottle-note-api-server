package app.bottlenote.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.common.constant.AuditPrincipalType;
import app.bottlenote.common.domain.AuditPrincipal;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionPage;
import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.dto.response.UserVisionDetailItem;
import app.bottlenote.vision.dto.response.VisionAnalysisDetailItem;
import app.bottlenote.vision.dto.response.VisionAnalysisSummaryItem;
import app.bottlenote.vision.dto.response.VisionRegistrationItem;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.fixture.InMemoryVisionAnalysisRepository;
import app.bottlenote.vision.fixture.InMemoryVisionRegistrationRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@DisplayName("[unit] [service] 분석 기록과 등록 요청 조회")
class VisionQueryServiceTest {
  private static final BottleLabel LABEL =
      new BottleLabel(true, true, "Unknown Malt 10yo", "", "UNKNOWN MALT", "", "", "");
  private static final String PHOTO_KEY =
      "server/vision/analyses/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg";

  private static final long USER_ID = 7L;

  private final InMemoryVisionRegistrationRepository requests =
      new InMemoryVisionRegistrationRepository();
  private final InMemoryVisionAnalysisRepository analyses =
      new InMemoryVisionAnalysisRepository(requests);
  private final VisionAnalysisQueryService analysisQuery = new VisionAnalysisQueryService(analyses);
  private final VisionRegistrationQueryService registrationQuery =
      new VisionRegistrationQueryService(requests);

  @Test
  @DisplayName("분석 기록 목록을 조회할 때 최근 기록부터 page와 size로 자르고 전체 건수를 담는다")
  void 분석_기록_목록을_페이지로_조회할_수_있다() {
    for (int i = 0; i < 5; i++) {
      analyses.save(analysis(VisionOutcome.NO_MATCH));
    }

    VisionPage<VisionAnalysisSummaryItem> second = analysisQuery.search(null, null, 1, 2);

    assertThat(second.totalElements()).isEqualTo(5);
    assertThat(second.content()).extracting(VisionAnalysisSummaryItem::id).containsExactly(3L, 2L);
    assertThat(analysisQuery.search(null, null, 2, 2).content())
        .extracting(VisionAnalysisSummaryItem::id)
        .containsExactly(1L);
    assertThat(analysisQuery.search(null, null, 3, 2).content()).isEmpty();
  }

  @Test
  @DisplayName("분석 기록 상세를 조회할 때 사진 key와 단계 기록을 담는다")
  void 분석_기록_상세를_조회할_수_있다() {
    VisionAnalysis saved = analyses.save(analysis(VisionOutcome.CANDIDATES));

    VisionAnalysisDetailItem detail = analysisQuery.getDetail(saved.getId());

    assertThat(detail.outcome()).isEqualTo(VisionOutcome.CANDIDATES);
    assertThat(detail.photoObjectKey()).isEqualTo(PHOTO_KEY);
    assertThat(detail.label()).isEqualTo(LABEL);
  }

  @Test
  @DisplayName("없는 분석 기록을 조회하면 ANALYSIS_NOT_FOUND 예외를 던진다")
  void 없는_분석_기록은_조회할_수_없다() {
    assertThatThrownBy(() -> analysisQuery.getDetail(404L))
        .isInstanceOfSatisfying(
            VisionException.class,
            e ->
                assertThat(e.getExceptionCode()).isEqualTo(VisionExceptionCode.ANALYSIS_NOT_FOUND));
  }

  @Test
  @DisplayName("본인이 올린 분석을 조회할 때 화면 표시 값과 등록 요청 유무를 담는다")
  void 본인_분석을_조회할_수_있다() {
    VisionAnalysis saved = owned(VisionOutcome.NO_MATCH, AuditPrincipalType.USER, USER_ID);

    UserVisionDetailItem before = analysisQuery.getUserDetail(USER_ID, saved.getId());
    requests.save(VisionRegistration.from(saved));
    UserVisionDetailItem after = analysisQuery.getUserDetail(USER_ID, saved.getId());

    assertThat(before.analysisId()).isEqualTo(saved.getId());
    assertThat(before.outcome()).isEqualTo(VisionOutcome.NO_MATCH);
    assertThat(before.photoObjectKey()).isEqualTo(PHOTO_KEY);
    assertThat(before.label()).isEqualTo(LABEL);
    assertThat(before.requested()).isFalse();
    assertThat(after.requested()).isTrue();
  }

  @Test
  @DisplayName("다른 사용자, 같은 번호의 관리자, 작성자가 없는 분석을 조회하면 ANALYSIS_NOT_FOUND 예외를 던진다")
  void 본인이_올리지_않은_분석은_조회할_수_없다() {
    long others = owned(VisionOutcome.NO_MATCH, AuditPrincipalType.USER, USER_ID + 1).getId();
    long admins = owned(VisionOutcome.NO_MATCH, AuditPrincipalType.ADMIN, USER_ID).getId();
    long unknown = analyses.save(analysis(VisionOutcome.NO_MATCH)).getId();

    for (long analysisId : List.of(others, admins, unknown)) {
      assertUserDetailNotFound(analysisId);
    }
  }

  @Test
  @DisplayName("본인이 올렸어도 실패한 분석을 조회하면 ANALYSIS_NOT_FOUND 예외를 던진다")
  void 실패한_본인_분석은_조회할_수_없다() {
    long failed = owned(VisionOutcome.FAILED, AuditPrincipalType.USER, USER_ID).getId();

    assertUserDetailNotFound(failed);
  }

  @Test
  @DisplayName("등록 요청 목록과 상세를 조회할 때 최근 요청부터 돌려준다")
  void 등록_요청을_조회할_수_있다() {
    for (int i = 0; i < 3; i++) {
      requests.save(VisionRegistration.from(analyses.save(analysis(VisionOutcome.NO_MATCH))));
    }

    VisionPage<VisionRegistrationItem> page = registrationQuery.search(null, 0, 2);

    assertThat(page.totalElements()).isEqualTo(3);
    assertThat(page.content()).extracting(VisionRegistrationItem::id).containsExactly(3L, 2L);
    assertThat(registrationQuery.getDetail(1L).analysisId()).isEqualTo(1L);
  }

  @Test
  @DisplayName("없는 등록 요청을 조회하면 REGISTRATION_NOT_FOUND 예외를 던진다")
  void 없는_등록_요청은_조회할_수_없다() {
    assertThatThrownBy(() -> registrationQuery.getDetail(404L))
        .isInstanceOfSatisfying(
            VisionException.class,
            e ->
                assertThat(e.getExceptionCode())
                    .isEqualTo(VisionExceptionCode.REGISTRATION_NOT_FOUND));
  }

  private void assertUserDetailNotFound(long analysisId) {
    assertThatThrownBy(() -> analysisQuery.getUserDetail(USER_ID, analysisId))
        .isInstanceOfSatisfying(
            VisionException.class,
            e ->
                assertThat(e.getExceptionCode()).isEqualTo(VisionExceptionCode.ANALYSIS_NOT_FOUND));
  }

  private VisionAnalysis owned(VisionOutcome outcome, AuditPrincipalType type, Long principalId) {
    VisionAnalysis analysis = analysis(outcome);
    ReflectionTestUtils.setField(
        analysis, "createPrincipal", new AuditPrincipal(principalId, type, "tester@example.com"));
    return analyses.save(analysis);
  }

  private static VisionAnalysis analysis(VisionOutcome outcome) {
    return VisionAnalysis.builder()
        .photoFingerprint("a".repeat(64))
        .photoObjectKey(PHOTO_KEY)
        .photoBytes(1000)
        .photoWidth(300)
        .photoHeight(200)
        .outcome(outcome)
        .label(LABEL)
        .stages(List.of())
        .elapsedMs(10)
        .build();
  }
}
