package app.bottlenote.vision.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.vision.constant.PhotoGateChoice;
import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.StageRecord;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionPage;
import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.support.VisionDatabaseTestSupport;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

@Tag("integration")
@DisplayName("[integration] vision 분석 기록 JPA 매핑")
class VisionJpaRepositoryIntegrationTest extends VisionDatabaseTestSupport {
  private static final String PHOTO_KEY =
      "server/vision/analyses/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg";
  private static final BottleLabel LABEL =
      new BottleLabel(true, true, "GlenAllachie 8yo", "글렌알라키 8년", "AGED 8", "Oloroso", "", "");

  @Autowired VisionAnalysisRepository analyses;
  @Autowired VisionRegistrationRepository requests;
  @Autowired EntityManager entityManager;

  @Test
  @DisplayName("분석 기록의 JSON, 소수, 열거형 컬럼을 저장하고 같은 값으로 읽는다")
  void 분석_기록을_저장하고_읽을_수_있다() {
    List<StageRecord> stages =
        List.of(
            new StageRecord(VisionStage.LABEL_CACHE, StageOutcome.MISS, 3),
            new StageRecord(VisionStage.LABEL_READING, StageOutcome.COMPLETED, 1200));
    Long id =
        analyses
            .save(
                analysis(VisionOutcome.CANDIDATES)
                    .candidateAlcoholIds(List.of(279L, 5424L))
                    .gateChoice(PhotoGateChoice.READY)
                    .gateConfidence(new BigDecimal("0.9512"))
                    .stages(stages)
                    .model("gpt-6-luna")
                    .inputTokens(130)
                    .outputTokens(25)
                    .build())
            .getId();
    entityManager.flush();
    entityManager.clear();

    VisionAnalysis found = analyses.findById(id).orElseThrow();

    assertThat(found.getLabel()).isEqualTo(LABEL);
    assertThat(found.getCandidateAlcoholIds()).containsExactly(279L, 5424L);
    assertThat(found.getStages()).isEqualTo(stages);
    assertThat(found.getGateChoice()).isEqualTo(PhotoGateChoice.READY);
    assertThat(found.getGateConfidence()).isEqualByComparingTo("0.9512");
    assertThat(found.getCreateAt()).isNotNull();
  }

  @Test
  @DisplayName("실패 기록은 실패 단계와 사유를 저장한다")
  void 실패_기록을_저장할_수_있다() {
    Long id =
        analyses
            .save(
                analysis(VisionOutcome.FAILED)
                    .label(null)
                    .failureStage(VisionStage.LABEL_READING)
                    .failureReason(VisionFailureReason.READER_UNAVAILABLE)
                    .build())
            .getId();
    entityManager.flush();
    entityManager.clear();

    VisionAnalysis found = analyses.findById(id).orElseThrow();
    assertThat(found.getFailureStage()).isEqualTo(VisionStage.LABEL_READING);
    assertThat(found.getFailureReason()).isEqualTo(VisionFailureReason.READER_UNAVAILABLE);
  }

  @Test
  @DisplayName("등록 요청은 분석 기록을 지워도 남고 분석 ID와 사진 key로 찾는다")
  void 등록_요청은_분석_기록과_따로_남는다() {
    VisionAnalysis analysis = analyses.save(analysis(VisionOutcome.NO_MATCH).build());
    requests.save(VisionRegistration.from(analysis));
    analyses.delete(analysis);
    entityManager.flush();
    entityManager.clear();

    assertThat(analyses.findById(analysis.getId())).isEmpty();
    assertThat(requests.findByAnalysisId(analysis.getId()))
        .hasValueSatisfying(
            request -> {
              assertThat(request.getLabel()).isEqualTo(LABEL);
              assertThat(request.getPhotoObjectKey()).isEqualTo(PHOTO_KEY);
            });
    assertThat(requests.findByAnalysisIdForUpdate(analysis.getId())).isPresent();
    assertThat(requests.existsByPhotoObjectKey(PHOTO_KEY)).isTrue();
    assertThat(requests.existsByPhotoObjectKey("vision/other.jpg")).isFalse();
  }

  @Test
  @DisplayName("같은 분석에 두 번째 요청을 저장하면 유일 키 위반이 난다")
  void 같은_분석의_요청은_하나만_저장된다() {
    VisionAnalysis analysis = analyses.save(analysis(VisionOutcome.NO_MATCH).build());
    requests.save(VisionRegistration.from(analysis));

    assertThatThrownBy(() -> requests.save(VisionRegistration.from(analysis)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  @DisplayName("분석 기록과 등록 요청의 페이지 조회는 최근 건부터 page와 size로 자르고 전체 건수를 돌려준다")
  void 최근_건부터_페이지로_조회할_수_있다() {
    List<Long> ids = new java.util.ArrayList<>();
    for (int i = 0; i < 3; i++) {
      VisionAnalysis saved = analyses.save(analysis(VisionOutcome.NO_MATCH).build());
      requests.save(VisionRegistration.from(saved));
      ids.add(saved.getId());
    }
    entityManager.flush();
    entityManager.clear();

    VisionPage<VisionAnalysis> analysisPage = analyses.findPage(0, 2);
    VisionPage<VisionRegistration> requestPage = requests.findPage(1, 2);

    assertThat(analysisPage.totalElements()).isEqualTo(3);
    assertThat(analysisPage.content())
        .extracting(VisionAnalysis::getId)
        .containsExactly(ids.get(2), ids.get(1));
    assertThat(requestPage.totalElements()).isEqualTo(3);
    assertThat(requestPage.content()).hasSize(1);
    assertThat(requestPage.content().get(0).getAnalysisId()).isEqualTo(ids.get(0));
    assertThat(requests.findById(requestPage.content().get(0).getId())).isPresent();
  }

  private static VisionAnalysis.VisionAnalysisBuilder analysis(VisionOutcome outcome) {
    return VisionAnalysis.builder()
        .photoFingerprint("a".repeat(64))
        .photoObjectKey(PHOTO_KEY)
        .photoBytes(1000)
        .photoWidth(300)
        .photoHeight(200)
        .outcome(outcome)
        .label(LABEL)
        .stages(List.of())
        .elapsedMs(10);
  }
}
