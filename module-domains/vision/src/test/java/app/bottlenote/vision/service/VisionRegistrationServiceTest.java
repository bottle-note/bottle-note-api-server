package app.bottlenote.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.common.constant.AuditPrincipalType;
import app.bottlenote.common.domain.AuditPrincipal;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.dto.response.VisionRegistrationItem;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.fixture.InMemoryVisionAnalysisRepository;
import app.bottlenote.vision.fixture.InMemoryVisionRegistrationRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@DisplayName("[unit] [service] 주류 등록 요청")
class VisionRegistrationServiceTest {
  private static final BottleLabel LABEL =
      new BottleLabel(true, true, "Unknown Malt 10yo", "", "UNKNOWN MALT", "", "", "");
  private static final String PHOTO_KEY =
      "server/vision/analyses/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg";

  private static final long USER_ID = 7L;

  private final InMemoryVisionAnalysisRepository analyses = new InMemoryVisionAnalysisRepository();
  private final InMemoryVisionRegistrationRepository requests =
      new InMemoryVisionRegistrationRepository();
  private final VisionRegistrationService service =
      new VisionRegistrationService(analyses, requests);

  @ParameterizedTest
  @EnumSource(
      value = VisionOutcome.class,
      names = {"CANDIDATES", "NO_MATCH"})
  @DisplayName("후보나 불일치로 끝난 분석은 라벨 값과 사진 key를 복사해 등록 요청을 만든다")
  void 주류를_찾지_못한_분석에_등록을_요청할_수_있다(VisionOutcome outcome) {
    VisionAnalysis analysis = analyses.save(analysis(outcome));

    VisionRegistrationItem item = service.request(analysis.getId());

    assertThat(item.analysisId()).isEqualTo(analysis.getId());
    assertThat(item.label()).isEqualTo(LABEL);
    assertThat(item.photoObjectKey()).isEqualTo(PHOTO_KEY);
  }

  @ParameterizedTest
  @EnumSource(
      value = VisionOutcome.class,
      names = {"MATCHED", "UNREADABLE", "NOT_BOTTLE", "FAILED"})
  @DisplayName("확정, 판독 불가, 병 아님, 실패로 끝난 분석은 REGISTRATION_NOT_ALLOWED 예외를 던진다")
  void 주류를_찾았거나_읽지_못한_분석은_요청할_수_없다(VisionOutcome outcome) {
    VisionAnalysis analysis = analyses.save(analysis(outcome));

    assertCode(analysis.getId(), VisionExceptionCode.REGISTRATION_NOT_ALLOWED);
    assertThat(requests.count()).isZero();
  }

  @Test
  @DisplayName("같은 분석에 다시 요청하면 새로 만들지 않고 기존 요청을 돌려준다")
  void 같은_분석의_요청은_하나다() {
    VisionAnalysis analysis = analyses.save(analysis(VisionOutcome.NO_MATCH));

    VisionRegistrationItem first = service.request(analysis.getId());
    VisionRegistrationItem second = service.request(analysis.getId());

    assertThat(second.id()).isEqualTo(first.id());
    assertThat(requests.count()).isEqualTo(1);
  }

  @Test
  @DisplayName("기존 요청의 근거가 접수 불가 상태라면 관리자만 이전 요청을 조회한다")
  void 관리자만_접수_불가_분석의_기존_요청을_조회한다() {
    var analysis = owned(VisionOutcome.NO_MATCH, AuditPrincipalType.USER, USER_ID);
    Long id = service.requestForUser(USER_ID, analysis.getId());
    ReflectionTestUtils.setField(analysis, "outcome", VisionOutcome.MATCHED);

    assertThat(service.request(analysis.getId()).id()).isEqualTo(id);
    assertUserCode(analysis.getId(), VisionExceptionCode.REGISTRATION_NOT_ALLOWED);
    assertThat(requests.count()).isOne();
  }

  @Test
  @DisplayName("분석 기록을 지워도 등록 요청의 라벨 값과 사진 key는 남는다")
  void 분석_기록을_지워도_요청의_근거가_남는다() {
    VisionAnalysis analysis = analyses.save(analysis(VisionOutcome.CANDIDATES));
    service.request(analysis.getId());

    analyses.delete(analysis);

    VisionRegistrationItem kept = service.request(analysis.getId());
    assertThat(kept.label()).isEqualTo(LABEL);
    assertThat(kept.photoObjectKey()).isEqualTo(PHOTO_KEY);
  }

  @Test
  @DisplayName("없는 분석에 요청하면 ANALYSIS_NOT_FOUND 예외를 던진다")
  void 없는_분석에는_요청할_수_없다() {
    assertCode(404L, VisionExceptionCode.ANALYSIS_NOT_FOUND);
  }

  @ParameterizedTest
  @EnumSource(
      value = VisionOutcome.class,
      names = {"CANDIDATES", "NO_MATCH"})
  @DisplayName("본인이 올린 분석에 요청하면 라벨 값과 사진 key를 복사하고 다시 요청해도 같은 요청 ID를 돌려준다")
  void 본인_분석에_등록을_요청할_수_있다(VisionOutcome outcome) {
    VisionAnalysis analysis = owned(outcome, AuditPrincipalType.USER, USER_ID);

    Long first = service.requestForUser(USER_ID, analysis.getId());
    Long second = service.requestForUser(USER_ID, analysis.getId());

    assertThat(second).isEqualTo(first);
    assertThat(requests.count()).isEqualTo(1);
    assertThat(requests.findById(first))
        .hasValueSatisfying(
            stored -> {
              assertThat(stored.getAnalysisId()).isEqualTo(analysis.getId());
              assertThat(stored.getLabel()).isEqualTo(LABEL);
              assertThat(stored.getPhotoObjectKey()).isEqualTo(PHOTO_KEY);
            });
  }

  @Test
  @DisplayName("관리자가 먼저 접수한 본인 분석에 요청하면 새로 만들지 않고 그 요청 ID를 돌려준다")
  void 관리자가_접수한_요청을_다시_만들지_않는다() {
    VisionAnalysis analysis = owned(VisionOutcome.NO_MATCH, AuditPrincipalType.USER, USER_ID);
    VisionRegistrationItem byAdmin = service.request(analysis.getId());

    assertThat(service.requestForUser(USER_ID, analysis.getId())).isEqualTo(byAdmin.id());
    assertThat(requests.count()).isEqualTo(1);
  }

  @ParameterizedTest
  @EnumSource(
      value = VisionOutcome.class,
      names = {"MATCHED", "UNREADABLE", "NOT_BOTTLE"})
  @DisplayName("주류를 찾았거나 읽지 못한 본인 분석에 요청하면 REGISTRATION_NOT_ALLOWED 예외를 던진다")
  void 요청할_수_없는_본인_분석은_거절한다(VisionOutcome outcome) {
    VisionAnalysis analysis = owned(outcome, AuditPrincipalType.USER, USER_ID);

    assertUserCode(analysis.getId(), VisionExceptionCode.REGISTRATION_NOT_ALLOWED);
    assertThat(requests.count()).isZero();
  }

  @Test
  @DisplayName("다른 사용자, 같은 번호의 관리자, 실패한 분석에 요청하면 ANALYSIS_NOT_FOUND 예외를 던지고 요청을 만들지 않는다")
  void 본인이_올리지_않았거나_실패한_분석에는_요청할_수_없다() {
    long others = owned(VisionOutcome.NO_MATCH, AuditPrincipalType.USER, USER_ID + 1).getId();
    long admins = owned(VisionOutcome.NO_MATCH, AuditPrincipalType.ADMIN, USER_ID).getId();
    long failed = owned(VisionOutcome.FAILED, AuditPrincipalType.USER, USER_ID).getId();

    for (long analysisId : List.of(others, admins, failed)) {
      assertUserCode(analysisId, VisionExceptionCode.ANALYSIS_NOT_FOUND);
    }
    assertThat(requests.count()).isZero();
  }

  @Test
  @DisplayName("분석 기록을 지운 뒤 본인이 다시 요청하면 기존 요청이 있어도 ANALYSIS_NOT_FOUND 예외를 던진다")
  void 삭제된_분석은_기존_요청으로_우회하지_않는다() {
    VisionAnalysis analysis = owned(VisionOutcome.NO_MATCH, AuditPrincipalType.USER, USER_ID);
    service.requestForUser(USER_ID, analysis.getId());

    analyses.delete(analysis);

    assertUserCode(analysis.getId(), VisionExceptionCode.ANALYSIS_NOT_FOUND);
    assertThat(requests.count()).isEqualTo(1);
  }

  private void assertUserCode(Long analysisId, VisionExceptionCode code) {
    assertThatThrownBy(() -> service.requestForUser(USER_ID, analysisId))
        .isInstanceOfSatisfying(
            VisionException.class, e -> assertThat(e.getExceptionCode()).isEqualTo(code));
  }

  private VisionAnalysis owned(VisionOutcome outcome, AuditPrincipalType type, Long principalId) {
    VisionAnalysis analysis = analysis(outcome);
    ReflectionTestUtils.setField(
        analysis, "createPrincipal", new AuditPrincipal(principalId, type, "tester@example.com"));
    return analyses.save(analysis);
  }

  private void assertCode(Long analysisId, VisionExceptionCode code) {
    assertThatThrownBy(() -> service.request(analysisId))
        .isInstanceOfSatisfying(
            VisionException.class, e -> assertThat(e.getExceptionCode()).isEqualTo(code));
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
