package app.bottlenote.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.alcohols.facade.payload.AlcoholMatchTargetItem;
import app.bottlenote.alcohols.fixture.FakeAlcoholMatchTargetFacade;
import app.bottlenote.vision.constant.VerificationStatus;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionVerification;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.fixture.InMemoryVisionAnalysisRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] [service] 분석 결과의 관리자 정답")
class VisionVerificationServiceTest {
  private static final long ADMIN_ID = 7L;

  private final InMemoryVisionAnalysisRepository analyses = new InMemoryVisionAnalysisRepository();
  private final FakeAlcoholMatchTargetFacade alcohols = new FakeAlcoholMatchTargetFacade();
  private final VisionVerificationService service =
      new VisionVerificationService(analyses, alcohols);

  @Test
  @DisplayName("정답 주류를 지정하면 상태, 주류, 기록한 관리자와 시각을 남기고 다시 기록하면 덮어쓴다")
  void 정답_주류를_기록한다() {
    alcohols.addAlcohol(alcohol(6273L));
    Long id = analyses.save(analysis()).getId();

    VisionVerification first = service.verify(id, VerificationStatus.ALCOHOL, 6273L, ADMIN_ID);
    VisionVerification second = service.verify(id, VerificationStatus.NOT_LISTED, null, ADMIN_ID);

    assertThat(first.status()).isEqualTo(VerificationStatus.ALCOHOL);
    assertThat(first.alcoholId()).isEqualTo(6273L);
    assertThat(first.verifiedBy()).isEqualTo(ADMIN_ID);
    assertThat(first.verifiedAt()).isNotNull();
    assertThat(second.alcoholId()).isNull();
    assertThat(analyses.findById(id).orElseThrow().verification().status())
        .isEqualTo(VerificationStatus.NOT_LISTED);
  }

  @Test
  @DisplayName("정답을 지우면 분석 기록의 정답이 비어 있다")
  void 정답을_지운다() {
    Long id = analyses.save(analysis()).getId();
    service.verify(id, VerificationStatus.UNUSABLE, null, ADMIN_ID);

    service.clear(id);

    assertThat(analyses.findById(id).orElseThrow().verification()).isNull();
  }

  @Test
  @DisplayName("상태와 주류의 조합이 맞지 않거나 주류·분석 기록이 없으면 거절한다")
  void 잘못된_정답을_거절한다() {
    alcohols.addAlcohol(alcohol(6273L));
    Long id = analyses.save(analysis()).getId();

    assertCode(
        () -> service.verify(id, VerificationStatus.ALCOHOL, null, ADMIN_ID),
        VisionExceptionCode.VERIFICATION_ALCOHOL_REQUIRED);
    assertCode(
        () -> service.verify(id, VerificationStatus.NOT_LISTED, 6273L, ADMIN_ID),
        VisionExceptionCode.VERIFICATION_ALCOHOL_NOT_ALLOWED);
    assertCode(
        () -> service.verify(id, VerificationStatus.ALCOHOL, 404L, ADMIN_ID),
        VisionExceptionCode.VERIFICATION_ALCOHOL_NOT_FOUND);
    assertCode(
        () -> service.verify(999L, VerificationStatus.UNUSABLE, null, ADMIN_ID),
        VisionExceptionCode.ANALYSIS_NOT_FOUND);
    assertThat(analyses.findById(id).orElseThrow().verification()).isNull();
  }

  private static void assertCode(Runnable call, VisionExceptionCode code) {
    assertThatThrownBy(call::run)
        .isInstanceOfSatisfying(
            VisionException.class, e -> assertThat(e.getExceptionCode()).isEqualTo(code));
  }

  private static VisionAnalysis analysis() {
    return VisionAnalysis.builder()
        .photoFingerprint("a".repeat(64))
        .photoObjectKey("server/vision/analyses/20261218/photo.jpg")
        .photoBytes(1000)
        .photoWidth(300)
        .photoHeight(200)
        .outcome(VisionOutcome.CANDIDATES)
        .stages(List.of())
        .elapsedMs(10)
        .build();
  }

  private static AlcoholMatchTargetItem alcohol(long id) {
    return new AlcoholMatchTargetItem(
        id,
        "탈리스커 10년",
        "Talisker 10yo",
        null,
        "10",
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }
}
