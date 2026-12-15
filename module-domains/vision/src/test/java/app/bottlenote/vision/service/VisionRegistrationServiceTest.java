package app.bottlenote.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

@Tag("unit")
@DisplayName("[unit] [service] 주류 등록 요청")
class VisionRegistrationServiceTest {
  private static final BottleLabel LABEL =
      new BottleLabel(true, true, "Unknown Malt 10yo", "", "UNKNOWN MALT", "", "", "");
  private static final String PHOTO_KEY =
      "server/vision/analyses/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg";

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
