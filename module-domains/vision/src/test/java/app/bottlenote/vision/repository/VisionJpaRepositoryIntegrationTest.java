package app.bottlenote.vision.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.vision.constant.PhotoGateChoice;
import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.LlmCall;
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
import java.util.Map;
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
  @DisplayName("이후 버전이 남긴 모르는 단계 값이 있어도 기록을 읽고 그 단계는 비워 둔다")
  void 모르는_단계_값이_있어도_기록을_읽는다() {
    Long id = analyses.save(analysis(VisionOutcome.CANDIDATES).build()).getId();
    entityManager.flush();
    entityManager
        .createNativeQuery("UPDATE vision_analyses SET stages = :stages WHERE id = :id")
        .setParameter(
            "stages",
            "[{\"stage\":\"LABEL_READING\",\"outcome\":\"COMPLETED\",\"elapsedMs\":1200},"
                + "{\"stage\":\"FUTURE_STAGE\",\"outcome\":\"FUTURE_OUTCOME\",\"elapsedMs\":30}]")
        .setParameter("id", id)
        .executeUpdate();
    entityManager.clear();

    VisionAnalysis found = analyses.findById(id).orElseThrow();

    assertThat(found.getStages())
        .containsExactly(
            new StageRecord(VisionStage.LABEL_READING, StageOutcome.COMPLETED, 1200),
            new StageRecord(null, null, 30));
  }

  @Test
  @DisplayName("LLM 호출 기록을 저장하고 같은 값으로 읽으며 이후 버전이 더한 속성은 건너뛴다")
  void LLM_호출_기록을_저장하고_읽는다() {
    LlmCall gate =
        new LlmCall(
            "PHOTO_GATE",
            "gpt-6-luna",
            "abcd1234abcd1234",
            "지시문",
            Map.of("READY", "준비됨"),
            "READY",
            Map.of("READY", 0.98),
            0.9,
            null,
            null,
            30,
            2,
            410L);
    Long id =
        analyses.save(analysis(VisionOutcome.NO_MATCH).llmCalls(List.of(gate)).build()).getId();
    entityManager.flush();
    entityManager
        .createNativeQuery(
            "UPDATE vision_analyses SET llm_calls = JSON_ARRAY_APPEND(llm_calls, '$', CAST('{\"stage\":\"FUTURE\",\"newField\":1,\"inputTokens\":1,\"outputTokens\":0}' AS JSON)) WHERE id = :id")
        .setParameter("id", id)
        .executeUpdate();
    entityManager.clear();

    VisionAnalysis found = analyses.findById(id).orElseThrow();

    assertThat(found.getLlmCalls()).hasSize(2);
    assertThat(found.getLlmCalls().getFirst()).isEqualTo(gate);
    assertThat(found.getLlmCalls().get(1).stage()).isEqualTo("FUTURE");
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

    VisionPage<VisionAnalysis> analysisPage = analyses.findPage(null, null, 0, 2);
    VisionPage<VisionRegistration> requestPage = requests.findPage(null, 1, 2);

    assertThat(analysisPage.totalElements()).isEqualTo(3);
    assertThat(analysisPage.content())
        .extracting(VisionAnalysis::getId)
        .containsExactly(ids.get(2), ids.get(1));
    assertThat(requestPage.totalElements()).isEqualTo(3);
    assertThat(requestPage.content()).hasSize(1);
    assertThat(requestPage.content().get(0).getAnalysisId()).isEqualTo(ids.get(0));
    assertThat(requests.findById(requestPage.content().get(0).getId())).isPresent();
  }

  @Test
  @DisplayName("라벨 이름에 검색어가 들어 있고 결과 종류가 같은 분석 기록만 조회한다")
  void 검색어와_결과로_분석_기록을_좁힐_수_있다() {
    BottleLabel talisker =
        new BottleLabel(true, true, "Talisker 10 Year Old", "탈리스커 10년", "100% PURE", "", "", "");
    Long matched = analyses.save(analysis(VisionOutcome.MATCHED).label(talisker).build()).getId();
    Long candidates =
        analyses.save(analysis(VisionOutcome.CANDIDATES).label(talisker).build()).getId();
    analyses.save(analysis(VisionOutcome.MATCHED).build());
    analyses.save(analysis(VisionOutcome.FAILED).label(null).build());
    entityManager.flush();
    entityManager.clear();

    assertThat(analyses.findPage("talisKER", null, 0, 10).content())
        .extracting(VisionAnalysis::getId)
        .containsExactly(candidates, matched);
    assertThat(analyses.findPage(" 탈리스커 ", VisionOutcome.MATCHED, 0, 10).content())
        .extracting(VisionAnalysis::getId)
        .containsExactly(matched);
    assertThat(analyses.findPage(null, VisionOutcome.FAILED, 0, 10).totalElements()).isEqualTo(1);
    // %와 _는 와일드카드가 아니라 글자 그대로 찾는다
    assertThat(analyses.findPage("100%", null, 0, 10).totalElements()).isEqualTo(2);
    assertThat(analyses.findPage("1_0", null, 0, 10).content()).isEmpty();
    assertThat(analyses.findPage("%", null, 0, 10).totalElements()).isEqualTo(2);
  }

  @Test
  @DisplayName("라벨 이름에 검색어가 들어 있는 등록 요청만 조회한다")
  void 검색어로_등록_요청을_좁힐_수_있다() {
    BottleLabel talisker =
        new BottleLabel(true, true, "Talisker 10 Year Old", "탈리스커 10년", "TALISKER", "", "", "");
    VisionAnalysis first = analyses.save(analysis(VisionOutcome.NO_MATCH).label(talisker).build());
    VisionAnalysis second = analyses.save(analysis(VisionOutcome.NO_MATCH).build());
    requests.save(VisionRegistration.from(first));
    requests.save(VisionRegistration.from(second));
    entityManager.flush();
    entityManager.clear();

    VisionPage<VisionRegistration> found = requests.findPage("탈리스커", 0, 10);

    assertThat(found.totalElements()).isEqualTo(1);
    assertThat(found.content().get(0).getAnalysisId()).isEqualTo(first.getId());
    assertThat(requests.findPage("", 0, 10).totalElements()).isEqualTo(2);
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
