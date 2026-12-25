package app.bottlenote.vision.service;

import static app.bottlenote.vision.constant.StageOutcome.COMPLETED;
import static app.bottlenote.vision.constant.StageOutcome.HIT;
import static app.bottlenote.vision.constant.StageOutcome.MISS;
import static app.bottlenote.vision.constant.StageOutcome.STOPPED;
import static app.bottlenote.vision.constant.VisionStage.ADMISSION;
import static app.bottlenote.vision.constant.VisionStage.CANDIDATE_LOOKUP;
import static app.bottlenote.vision.constant.VisionStage.EVIDENCE;
import static app.bottlenote.vision.constant.VisionStage.LABEL_CACHE;
import static app.bottlenote.vision.constant.VisionStage.LABEL_READING;
import static app.bottlenote.vision.constant.VisionStage.PHOTO_GATE;
import static app.bottlenote.vision.constant.VisionStage.PREPROCESS;
import static app.bottlenote.vision.constant.VisionStage.SCORING;
import static app.bottlenote.vision.fixture.VisionTestPhotos.jpeg;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.vision.constant.PhotoGateChoice;
import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.StageRecord;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.dto.request.VisionAnalysisRequest;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.fixture.FakeCandidatePicker;
import app.bottlenote.vision.fixture.FakeLabelReader;
import app.bottlenote.vision.fixture.FakePhotoGate;
import app.bottlenote.vision.fixture.FakeUserAnalysisAdmission;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.UnexpectedRollbackException;

@Tag("unit")
@DisplayName("[unit] [service] 라벨 사진 분석 파이프라인")
class VisionAnalysisServiceTest {
  private static final long ADMIN_ID = 7L;
  private static final BottleLabel GLENALLACHIE =
      new BottleLabel(true, true, "GlenAllachie 8yo", "글렌알라키 8년", "AGED 8 YEARS", "", "", "");
  private static final AlcoholLabelCandidateItem EIGHT =
      new AlcoholLabelCandidateItem(279L, "글렌알라키 8년", "GlenAllachie 8yo", "8", null);
  private static final AlcoholLabelCandidateItem EIGHT_FINISH =
      new AlcoholLabelCandidateItem(
          5424L, "글렌알라키 8년 버진 오크 피니시", "GlenAllachie 8yo Virgin Oak Finish", "8", null);
  private static final AlcoholLabelSearchInfo GLENALLACHIE_8 =
      new AlcoholLabelSearchInfo(List.of("glenallachie", "글렌알라키"), 8);

  private VisionPipeline pipeline = new VisionPipeline(null);

  @Nested
  @DisplayName("사용자 분석 차감")
  class UserCharge {
    private final FakeUserAnalysisAdmission admission = new FakeUserAnalysisAdmission();
    private final UserVisionService userService =
        new UserVisionService(admission, pipeline.service);
    private final byte[] photo = jpeg(400, 200);

    @Test
    @DisplayName("스트림은 GATE 설정과 캐시 장애에도 사진 판정 없이 라벨에서 판독 불가를 확인하고 한 번 차감한다")
    void 판독_결과로_사진을_판정한다() {
      var gated = new VisionPipeline(0.8);
      gated.gate.judges(PhotoGateChoice.NO_BOTTLE, 0.99);
      gated.cache.failAccess();
      gated.reader.reads(new BottleLabel(true, false, "", "", "", "", "", ""));
      var result =
          new UserVisionService(admission, gated.service)
              .analyze(1, photo, VisionAnalysisSession.stream(VisionAnalysisObserver.NONE));
      assertThat(result.result()).isInstanceOf(VisionAnalysisResult.Unreadable.class);
      assertThat(stagesOf(result.result())).doesNotContain(VisionStage.PHOTO_GATE);
      assertThat(gated.gate.callCount()).isZero();
      assertThat(gated.reader.callCount()).isOne();
      assertThat(gated.picker.requests()).isEmpty();
      assertThat(result.quota().used()).isOne();
    }

    @Test
    @DisplayName("라벨 판독 후 한도 확인이 실패하면 추가 모델을 호출하지 않고 기존 후보를 보존한다")
    void 판독_후_한도_장애에서_점수만_생략한다() {
      pipeline.reader.reads(new BottleLabel(true, true, "GlenAllachie", "", "", "", "", ""));
      pipeline.catalog.respond(
          AlcoholLabelSearchInfo.of(List.of("glenallachie")), List.of(EIGHT_FINISH, EIGHT));
      pipeline.picker.picks(5424L, Map.of(279L, 0.1, 5424L, 0.85));
      var session =
          VisionAnalysisSession.stream(
              stage -> {
                if (stage == SCORING) admission.failQuota();
              });
      var result = userService.analyze(1, photo, session);
      assertThat(pipeline.picker.requests()).isEmpty();
      assertThat(result.charged()).isTrue();
      assertThat(result.quota()).isNull();
      assertThat(savedAnalysis(result.result()).getCandidateAlcoholIds())
          .isEqualTo(List.of(279L, 5424L));
    }

    @Test
    @DisplayName("정렬에 쓴 원점수만 해당 요청에 전달하고 판정 보류나 실패 시에는 전달하지 않는다")
    void 요청별로_정렬_점수를_전달한다() {
      pipeline.reader.reads(new BottleLabel(true, true, "GlenAllachie", "", "", "", "", ""));
      pipeline.catalog.respond(
          AlcoholLabelSearchInfo.of(List.of("glenallachie")), List.of(EIGHT_FINISH, EIGHT));
      var received = new ArrayList<Map<Long, Double>>();
      var observer =
          new VisionAnalysisObserver() {
            @Override
            public void onStageStarted(VisionStage stage) {}

            @Override
            public void onCandidatesRanked(Map<Long, Double> scores) {
              received.add(scores);
            }
          };
      var scores = Map.of(279L, 0.1, 5424L, 0.85);
      pipeline.picker.picks(5424L, scores);
      userService.analyze(1, photo, VisionAnalysisSession.stream(observer));
      assertThat(received).containsExactly(scores);

      userService.analyze(1, photo);
      pipeline.picker.answersNone();
      userService.analyze(1, photo, VisionAnalysisSession.stream(observer));
      pipeline.picker.fails("TIMEOUT");
      userService.analyze(1, photo, VisionAnalysisSession.stream(observer));
      assertThat(pipeline.picker.requests()).hasSize(4);
      assertThat(received).containsExactly(scores);
    }

    @ParameterizedTest
    @CsvSource({"7999999999, true", "8000000000, false", "9999999999, false"})
    @DisplayName("재정렬 시작 시각이 8초 이상이면 결정 모델을 생략하고 검색 순서로 저장한다")
    void 재정렬_시작_시각을_제한한다(long elapsed, boolean shouldPick) {
      pipeline.reader.reads(new BottleLabel(true, true, "GlenAllachie", "", "", "", "", ""));
      pipeline.catalog.respond(
          AlcoholLabelSearchInfo.of(List.of("glenallachie")), List.of(EIGHT_FINISH, EIGHT));
      pipeline.picker.picks(5424L, Map.of(279L, 0.1, 5424L, 0.85));
      var clock = new AtomicLong();
      var session =
          new VisionAnalysisSession(
              stage -> {
                if (stage == SCORING) clock.set(elapsed);
              },
              clock::get);

      var result = userService.analyze(1, photo, session).result();

      assertThat(result).isInstanceOf(VisionAnalysisResult.Candidates.class);
      assertThat(pipeline.picker.requests()).hasSize(shouldPick ? 1 : 0);
      assertThat(stagesOf(result).contains(VisionStage.CANDIDATE_PICK)).isEqualTo(shouldPick);
      assertThat(savedAnalysis(result).getCandidateAlcoholIds())
          .isEqualTo(shouldPick ? List.of(5424L, 279L) : List.of(279L, 5424L));
      assertThat(userService.quota(1).remaining()).isEqualTo(9);
    }

    @Test
    @DisplayName("대기열에서 이미 10초가 지났으면 예약과 분석을 시작하지 않는다")
    void 대기_시간도_기한에_포함한다() {
      var session =
          new VisionAnalysisSession(
              VisionAnalysisObserver.NONE, () -> TimeUnit.SECONDS.toNanos(10));
      assertThatThrownBy(() -> userService.analyze(1, photo, session))
          .isInstanceOfSatisfying(
              VisionException.class,
              e ->
                  assertThat(e.getExceptionCode()).isEqualTo(VisionExceptionCode.ANALYSIS_TIMEOUT));
      assertThat(session.charged()).isFalse();
      assertThat(userService.quota(1).remaining()).isEqualTo(10);
      assertThat(pipeline.reader.callCount()).isZero();
      assertThat(pipeline.storage.count()).isZero();
    }

    @Test
    @DisplayName("모델 전송 후 저장 직전에 만료되면 한 번만 차감하고 사진을 저장하지 않는다")
    void 저장_전에도_기한을_검사한다() {
      pipeline.reader.reads(GLENALLACHIE);
      var clock = new AtomicLong();
      var session =
          new VisionAnalysisSession(
              stage -> {
                if (stage == VisionStage.RECORD) clock.set(TimeUnit.SECONDS.toNanos(10));
              },
              clock::get);
      assertThatThrownBy(() -> userService.analyze(1, photo, session))
          .isInstanceOfSatisfying(
              VisionException.class,
              e ->
                  assertThat(e.getExceptionCode()).isEqualTo(VisionExceptionCode.ANALYSIS_TIMEOUT));
      assertThat(session.charged()).isTrue();
      assertThat(userService.quota(1).remaining()).isEqualTo(9);
      assertThat(userService.quota(1).pending()).isZero();
      assertThat(pipeline.storage.count()).isZero();
    }

    @Test
    @DisplayName("완료 직후 잔여량만 조회하지 못해도 분석 ID와 차감 결과를 돌려준다")
    void 잔여량_장애에서_분석을_보존한다() {
      pipeline.reader.reads(GLENALLACHIE);
      admission.failQuota();
      var result = userService.analyze(1, photo);
      assertThat(result.charged()).isTrue();
      assertThat(result.result()).isNotInstanceOf(VisionAnalysisResult.Failed.class);
      assertThat(result.result().report().analysisId()).isNotNull();
      assertThat(result.quota()).isNull();
    }

    @Test
    @DisplayName("기록 저장 실패 시 모델을 호출한 첫 요청만 차감하고 캐시 요청은 복구한다")
    void 기록_실패_시_전송_여부를_확인한다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.analyses.failOnSave();
      var first = userService.analyze(1, photo);
      var cached = userService.analyze(1, photo);
      assertThat(first.charged()).isTrue();
      assertThat(cached.charged()).isFalse();
      assertThat(cached.result().report().labelCacheHit()).isTrue();
      for (var result : List.of(first, cached)) {
        assertThat(result.result())
            .isInstanceOfSatisfying(
                VisionAnalysisResult.Failed.class,
                failure ->
                    assertThat(failure.reason()).isEqualTo(VisionFailureReason.RECORD_FAILED));
      }
      assertThat(userService.quota(1).remaining()).isEqualTo(9);
    }

    @Test
    @DisplayName("판독 캐시 적중 후 후보 정렬만 호출해도 기록 실패 시 차감을 유지한다")
    void 후보_정렬만_호출해도_차감한다() {
      pipeline.reader.reads(new BottleLabel(true, true, "GlenAllachie", "", "", "", "", ""));
      pipeline.catalog.respond(
          AlcoholLabelSearchInfo.of(List.of("glenallachie")), List.of(EIGHT_FINISH, EIGHT));
      pipeline.picker.answersNone();
      analyze(photo);
      pipeline.analyses.failOnSave();
      var result = userService.analyze(1, photo);
      assertThat(result.result().report().labelCacheHit()).isTrue();
      assertThat(result.result()).isInstanceOf(VisionAnalysisResult.Failed.class);
      assertThat(pipeline.picker.requests()).hasSize(2);
      assertThat(result.charged()).isTrue();
      assertThat(userService.quota(1).remaining()).isEqualTo(9);
    }

    @Test
    @DisplayName("사진 판정과 판독이 모두 설정되지 않으면 차감하지 않는다")
    void 전송_없이_실패하면_예약을_복구한다() {
      pipeline.gate.fails("NOT_CONFIGURED");
      var result = userService.analyze(1, photo);
      assertThat(result.result()).isInstanceOf(VisionAnalysisResult.Failed.class);
      assertThat(result.charged()).isFalse();
      assertThat(userService.quota(1).remaining()).isEqualTo(10);
    }

    @Test
    @DisplayName("사진 판정만 전송하고 판독을 생략해도 한 장을 차감한다")
    void 사진_판정에서_멈춰도_차감한다() {
      var gated = new VisionPipeline(0.8);
      gated.gate.judges(PhotoGateChoice.NO_BOTTLE, 0.99);
      var result = new UserVisionService(admission, gated.service).analyze(1, photo);
      assertThat(result.result()).isInstanceOf(VisionAnalysisResult.NotBottle.class);
      assertThat(gated.reader.callCount()).isZero();
      assertThat(result.charged()).isTrue();
      assertThat(result.quota().used()).isOne();
    }

    @Test
    @DisplayName("캐시 저장과 차감 취소가 모두 실패하면 미차감을 단정하지 않고 한도 확인 오류를 반환한다")
    void 취소_실패시_한도_확인_오류를_반환한다() {
      pipeline.reader.reads(GLENALLACHIE);
      analyze(photo);
      pipeline.transactionManager.failCommitWith(new UnexpectedRollbackException("롤백"));
      admission.failRefund();
      assertThatThrownBy(() -> userService.analyze(1, photo))
          .isInstanceOfSatisfying(
              VisionException.class,
              e ->
                  assertThat(e.getExceptionCode())
                      .isEqualTo(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE));
      assertThat(userService.quota(1).used()).isOne();
      assertThat(userService.quota(1).pending()).isZero();
    }

    @Test
    @DisplayName("DB 커밋이 실패하면 모델을 전송한 요청만 차감을 유지한다")
    void 캐시_차감_후_커밋에_실패하면_한도를_복구한다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.transactionManager.failCommitWith(new UnexpectedRollbackException("롤백"));
      var first = userService.analyze(1, photo);
      var cached = userService.analyze(1, photo);
      assertThat(first.charged()).isTrue();
      assertThat(cached.result().report().labelCacheHit()).isTrue();
      assertThat(cached.result()).isInstanceOf(VisionAnalysisResult.Failed.class);
      assertThat(cached.charged()).isFalse();
      assertThat(pipeline.storage.count()).isZero();
      assertThat(userService.quota(1).remaining()).isEqualTo(9);
      assertThat(userService.quota(1).pending()).isZero();
    }

    @Test
    @DisplayName("전송 전에 Redis 차감 응답을 잃으면 모델은 호출하지 않고 이번 차감만 취소한다")
    void 전송_전_차감_응답_유실을_복구한다() {
      pipeline.reader.reads(GLENALLACHIE);
      admission.loseChargeResponse();
      assertThatThrownBy(() -> userService.analyze(1, photo))
          .isInstanceOfSatisfying(
              VisionException.class,
              e ->
                  assertThat(e.getExceptionCode())
                      .isEqualTo(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE));
      assertThat(pipeline.gate.callCount()).isZero();
      assertThat(pipeline.reader.callCount()).isZero();
      assertThat(userService.quota(1).used()).isZero();
      assertThat(userService.quota(1).pending()).isZero();
    }

    @Test
    @DisplayName("한도를 확정하지 못하면 병렬 판정과 판독을 둘 다 중단하고 예약을 반납한다")
    void 차감_실패시_호출하지_않는다() {
      pipeline.reader.reads(GLENALLACHIE);
      admission.failCharge();
      assertThatThrownBy(() -> userService.analyze(1, photo))
          .isInstanceOfSatisfying(
              VisionException.class,
              e ->
                  assertThat(e.getExceptionCode())
                      .isEqualTo(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE));
      assertThat(pipeline.gate.callCount()).isZero();
      assertThat(pipeline.reader.callCount()).isZero();
      assertThat(userService.quota(1).remaining()).isEqualTo(10);
    }
  }

  @Nested
  @DisplayName("결과 종류")
  class Outcomes {

    @Test
    @DisplayName("라벨을 읽어 첫 후보를 확정하면 확정 결과를 돌려주고 단계와 사용량을 기록한다")
    void 제품을_확정할_수_있다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.catalog.respond(GLENALLACHIE_8, List.of(EIGHT));

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result)
          .isInstanceOfSatisfying(
              VisionAnalysisResult.Matched.class,
              matched -> assertThat(matched.alcohol()).isEqualTo(CandidateAlcohol.from(EIGHT)));
      assertThat(stagesOf(result))
          .containsExactly(
              ADMISSION,
              PREPROCESS,
              LABEL_CACHE,
              PHOTO_GATE,
              LABEL_READING,
              EVIDENCE,
              CANDIDATE_LOOKUP,
              SCORING);
      VisionAnalysis saved = savedAnalysis(result);
      assertThat(saved.getOutcome()).isEqualTo(VisionOutcome.MATCHED);
      assertThat(saved.getMatchedAlcoholId()).isEqualTo(279L);
      assertThat(saved.getCandidateAlcoholIds()).containsExactly(279L);
      assertThat(saved.getLabel()).isEqualTo(GLENALLACHIE);
      assertThat(saved.getGateChoice()).isEqualTo(PhotoGateChoice.READY);
      assertThat(saved.getGateConfidence()).isEqualByComparingTo(new BigDecimal("0.9000"));
      assertThat(saved.getModel()).isEqualTo(FakeLabelReader.MODEL);
      assertThat(saved.getInputTokens()).isEqualTo(130);
      assertThat(saved.getOutputTokens()).isEqualTo(25);
      assertThat(saved.getStages()).isEqualTo(result.report().stages());
      assertThat(pipeline.storage.find(saved.getPhotoObjectKey()))
          .hasValueSatisfying(stored -> assertThat(stored).hasSize(saved.getPhotoBytes()));
      assertThat(pipeline.admission.heldSlots()).isZero();
    }

    @Test
    @DisplayName("확정하지 못하면 순위대로 후보를 돌려주고 후보 ID를 순서대로 기록한다")
    void 후보를_돌려줄_수_있다() {
      pipeline.reader.reads(new BottleLabel(true, true, "GlenAllachie", "", "", "", "", ""));
      pipeline.catalog.respond(
          AlcoholLabelSearchInfo.of(List.of("glenallachie")), List.of(EIGHT_FINISH, EIGHT));

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result).isInstanceOf(VisionAnalysisResult.Candidates.class);
      assertThat(savedAnalysis(result).getCandidateAlcoholIds()).containsExactly(279L, 5424L);
    }

    @Test
    @DisplayName("후보가 둘 이상이면 결정 모델이 고른 순서로 후보를 다시 매겨 기록하고 확정하지는 않는다")
    void 후보_고르기로_순서를_바꾼다() {
      pipeline.reader.reads(new BottleLabel(true, true, "GlenAllachie", "", "", "", "", ""));
      pipeline.catalog.respond(
          AlcoholLabelSearchInfo.of(List.of("glenallachie")), List.of(EIGHT_FINISH, EIGHT));
      pipeline.picker.picks(5424L, Map.of(279L, 0.1, 5424L, 0.85));

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result).isInstanceOf(VisionAnalysisResult.Candidates.class);
      assertThat(savedAnalysis(result).getCandidateAlcoholIds()).containsExactly(5424L, 279L);
      assertThat(stagesOf(result)).endsWith(VisionStage.SCORING, VisionStage.CANDIDATE_PICK);
      assertThat(pipeline.picker.requests()).hasSize(1);
      assertThat(savedAnalysis(result).getInputTokens())
          .isEqualTo(
              FakeLabelReader.USAGE.inputTokens()
                  + FakePhotoGate.USAGE.inputTokens()
                  + FakeCandidatePicker.USAGE.inputTokens());
    }

    @Test
    @DisplayName("결정 모델이 후보 중에 없다고 답하거나 호출이 실패하면 글자 점수 순서를 그대로 둔다")
    void 고르지_못하면_순서를_유지한다() {
      pipeline.reader.reads(new BottleLabel(true, true, "GlenAllachie", "", "", "", "", ""));
      pipeline.catalog.respond(
          AlcoholLabelSearchInfo.of(List.of("glenallachie")), List.of(EIGHT_FINISH, EIGHT));

      pipeline.picker.answersNone();
      VisionAnalysisResult none = analyze(jpeg(400, 200));
      pipeline.picker.fails("TIMEOUT");
      VisionAnalysisResult failed = analyze(jpeg(400, 201));

      assertThat(savedAnalysis(none).getCandidateAlcoholIds()).containsExactly(279L, 5424L);
      assertThat(savedAnalysis(failed).getCandidateAlcoholIds()).containsExactly(279L, 5424L);
      assertThat(failed).isInstanceOf(VisionAnalysisResult.Candidates.class);
      assertThat(failed.report().stages().getLast())
          .isEqualTo(
              new StageRecord(
                  VisionStage.CANDIDATE_PICK,
                  StageOutcome.FAILED,
                  failed.report().stages().getLast().elapsedMs()));
    }

    @Test
    @DisplayName("결정 모델이 포장만 다른 후보 중 하나를 고르면 근거가 없으므로 글자 점수 순서를 그대로 둔다")
    void 포장만_다른_후보를_고르면_순서를_유지한다() {
      AlcoholLabelCandidateItem old =
          new AlcoholLabelCandidateItem(
              245L, "글렌피딕 15년 (구형)", "Glenfiddich 15yo Solera (Old Packaging)", "15", null);
      AlcoholLabelCandidateItem current =
          new AlcoholLabelCandidateItem(8842L, "글렌피딕 15년", "Glenfiddich 15yo Solera", "15", null);
      pipeline.reader.reads(new BottleLabel(true, true, "Glenfiddich", "", "", "", "", ""));
      pipeline.catalog.respond(
          AlcoholLabelSearchInfo.of(List.of("glenfiddich")), List.of(old, current));
      pipeline.picker.picks(8842L, Map.of(245L, 0.1, 8842L, 0.84));

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(savedAnalysis(result).getCandidateAlcoholIds()).containsExactly(245L, 8842L);
      assertThat(pipeline.picker.requests()).hasSize(1);
    }

    @Test
    @DisplayName("후보가 하나뿐이거나 확정했으면 후보 고르기를 부르지 않는다")
    void 후보가_하나면_고르지_않는다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.catalog.respond(GLENALLACHIE_8, List.of(EIGHT));

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result).isInstanceOf(VisionAnalysisResult.Matched.class);
      assertThat(pipeline.picker.requests()).isEmpty();
      assertThat(stagesOf(result)).doesNotContain(VisionStage.CANDIDATE_PICK);
    }

    @Test
    @DisplayName("후보가 없거나 검색어가 없으면 불일치로 끝낸다")
    void 불일치로_끝낼_수_있다() {
      pipeline.reader.reads(GLENALLACHIE);
      VisionAnalysisResult noCandidate = analyze(jpeg(400, 200));
      pipeline.reader.reads(new BottleLabel(true, true, "12", "", "40%", "", "", ""));
      VisionAnalysisResult noTerms = analyze(jpeg(400, 201));

      assertThat(noCandidate).isInstanceOf(VisionAnalysisResult.NoMatch.class);
      assertThat(noTerms).isInstanceOf(VisionAnalysisResult.NoMatch.class);
      assertThat(stagesOf(noTerms)).endsWith(EVIDENCE).doesNotContain(CANDIDATE_LOOKUP);
    }

    @Test
    @DisplayName("판독 결과에 병이 없으면 병 아님, 글자를 읽지 못했으면 판독 불가로 끝내고 후보를 찾지 않는다")
    void 판독_결과로_병_아님과_판독_불가를_가린다() {
      pipeline.reader.reads(new BottleLabel(false, false, "", "", "", "", "", ""));
      VisionAnalysisResult notBottle = analyze(jpeg(400, 200));
      pipeline.reader.reads(new BottleLabel(true, false, "", "", "", "", "", ""));
      VisionAnalysisResult unreadable = analyze(jpeg(400, 201));

      assertThat(notBottle).isInstanceOf(VisionAnalysisResult.NotBottle.class);
      assertThat(unreadable).isInstanceOf(VisionAnalysisResult.Unreadable.class);
      assertThat(stagesOf(unreadable)).endsWith(LABEL_READING);
      assertThat(pipeline.catalog.queries()).isEmpty();
    }
  }

  @Nested
  @DisplayName("사진 판정")
  class PhotoGateCase {

    @Test
    @DisplayName("기준값이 없으면 병 없음 판정을 기록만 하고 라벨 판독을 호출한다")
    void 기준값이_없으면_판정을_기록만_한다() {
      pipeline.gate.judges(PhotoGateChoice.NO_BOTTLE, 0.99);
      pipeline.reader.reads(GLENALLACHIE);

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(pipeline.reader.callCount()).isEqualTo(1);
      assertThat(result).isInstanceOf(VisionAnalysisResult.NoMatch.class);
      assertThat(outcomeOf(result, PHOTO_GATE)).isEqualTo(COMPLETED);
      assertThat(savedAnalysis(result).getGateChoice()).isEqualTo(PhotoGateChoice.NO_BOTTLE);
    }

    @Test
    @DisplayName("사진 판정에 실패해도 라벨 판독으로 넘기고 판정은 비워 기록한다")
    void 판정_실패는_라벨_판독으로_넘긴다() {
      pipeline = new VisionPipeline(0.8);
      pipeline.gate.fails("TIMEOUT");
      pipeline.reader.reads(GLENALLACHIE);

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(pipeline.reader.callCount()).isEqualTo(1);
      assertThat(outcomeOf(result, PHOTO_GATE)).isEqualTo(StageOutcome.FAILED);
      assertThat(savedAnalysis(result).getGateChoice()).isNull();
    }

    @ParameterizedTest(name = "{0} {1} (기준값 0.8) -> {2}")
    @CsvSource({
      "NO_BOTTLE, 0.8, NOT_BOTTLE",
      "UNREADABLE_LABEL, 0.95, UNREADABLE",
      "NO_BOTTLE, 0.79, NO_MATCH",
      "UNCERTAIN, 0.99, NO_MATCH",
      "READY, 0.99, NO_MATCH"
    })
    @DisplayName("기준값 이상의 확률로 병 없음이나 판독 불가가 나오면 라벨 판독 없이 끝낸다")
    void 기준값을_넘는_판정은_라벨_판독_없이_끝낸다(
        PhotoGateChoice choice, double probability, VisionOutcome expected) {
      pipeline = new VisionPipeline(0.8);
      pipeline.gate.judges(choice, probability);
      pipeline.reader.reads(GLENALLACHIE);

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result.outcome()).isEqualTo(expected);
      boolean stopped = expected != VisionOutcome.NO_MATCH;
      assertThat(pipeline.reader.callCount()).isEqualTo(stopped ? 0 : 1);
      if (stopped) {
        assertThat(stagesOf(result)).endsWith(PHOTO_GATE);
        assertThat(outcomeOf(result, PHOTO_GATE)).isEqualTo(STOPPED);
        assertThat(savedAnalysis(result).getLabel()).isNull();
      }
    }
  }

  @Nested
  @DisplayName("판독 캐시")
  class LabelCacheCase {

    @Test
    @DisplayName("같은 사진은 사진 판정과 라벨 판독을 재사용하고 후보는 다시 조회한다")
    void 같은_사진의_판독을_재사용하고_후보는_다시_조회한다() {
      byte[] photo = jpeg(400, 200);
      pipeline.reader.reads(GLENALLACHIE);
      analyze(photo);
      int queriesBefore = pipeline.catalog.queries().size();
      pipeline.catalog.respond(GLENALLACHIE_8, List.of(EIGHT));

      VisionAnalysisResult second = analyze(photo);

      assertThat(second).isInstanceOf(VisionAnalysisResult.Matched.class);
      assertThat(pipeline.gate.callCount()).isEqualTo(1);
      assertThat(pipeline.reader.callCount()).isEqualTo(1);
      assertThat(pipeline.catalog.queries()).hasSizeGreaterThan(queriesBefore);
      assertThat(stagesOf(second))
          .containsExactly(ADMISSION, PREPROCESS, LABEL_CACHE, EVIDENCE, CANDIDATE_LOOKUP, SCORING);
      assertThat(outcomeOf(second, LABEL_CACHE)).isEqualTo(HIT);
      VisionAnalysis saved = savedAnalysis(second);
      assertThat(saved.isLabelCacheHit()).isTrue();
      assertThat(saved.getModel()).isEqualTo(FakeLabelReader.MODEL);
      assertThat(saved.getInputTokens()).isZero();

      analyze(jpeg(400, 201));
      assertThat(pipeline.reader.callCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("공급자가 응답했지만 출력이 잘못되면 캐시하지 않고 응답 모델과 판정·판독 토큰 합계를 기록한다")
    void 잘못된_출력도_사용량을_기록한다() {
      byte[] photo = jpeg(400, 200);
      pipeline.reader.rejectsOutput();

      VisionAnalysisResult first = analyze(photo);
      VisionAnalysisResult second = analyze(photo);

      VisionAnalysis saved = savedAnalysis(first);
      assertThat(saved.getOutcome()).isEqualTo(VisionOutcome.FAILED);
      assertThat(saved.getFailureReason()).isEqualTo(VisionFailureReason.INVALID_LABEL_OUTPUT);
      assertThat(saved.getModel()).isEqualTo(FakeLabelReader.MODEL);
      assertThat(saved.getInputTokens()).isEqualTo(130);
      assertThat(saved.getOutputTokens()).isEqualTo(25);
      assertThat(outcomeOf(second, LABEL_CACHE)).isEqualTo(MISS);
      assertThat(pipeline.reader.callCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("같은 사진이어도 설정 모델이 바뀌면 캐시를 쓰지 않고 다시 판독한다")
    void 설정_모델이_바뀌면_다시_판독한다() {
      byte[] photo = jpeg(400, 200);
      pipeline.reader.reads(GLENALLACHIE);
      analyze(photo);
      pipeline.reader.useModel("fake-label-reader-v2");

      VisionAnalysisResult second = analyze(photo);

      assertThat(outcomeOf(second, LABEL_CACHE)).isEqualTo(MISS);
      assertThat(pipeline.reader.callCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("실패한 판독은 캐시하지 않아 같은 사진을 다시 판독한다")
    void 실패한_판독은_다시_호출한다() {
      byte[] photo = jpeg(400, 200);
      pipeline.reader.fails(VisionFailureReason.READER_UNAVAILABLE);

      VisionAnalysisResult first = analyze(photo);
      pipeline.reader.reads(GLENALLACHIE);
      VisionAnalysisResult second = analyze(photo);

      assertThat(first)
          .isEqualTo(
              new VisionAnalysisResult.Failed(
                  first.report(), LABEL_READING, VisionFailureReason.READER_UNAVAILABLE));
      VisionAnalysis failed = savedAnalysis(first);
      assertThat(failed.getOutcome()).isEqualTo(VisionOutcome.FAILED);
      assertThat(failed.getFailureStage()).isEqualTo(LABEL_READING);
      assertThat(failed.getFailureReason()).isEqualTo(VisionFailureReason.READER_UNAVAILABLE);
      assertThat(outcomeOf(second, LABEL_CACHE)).isEqualTo(MISS);
      assertThat(pipeline.reader.callCount()).isEqualTo(2);
    }
  }

  @Nested
  @DisplayName("한도와 전처리")
  class Guards {

    @ParameterizedTest
    @CsvSource({"CONCURRENCY_LIMIT_EXCEEDED", "CALL_LIMIT_EXCEEDED"})
    @DisplayName("한도를 넘으면 사진을 다루지 않고 모델도 호출하지 않으며 기록을 남기지 않는다")
    void 한도를_넘으면_거절한다(VisionFailureReason reason) {
      pipeline.admission.rejectWith(reason);

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result)
          .isEqualTo(new VisionAnalysisResult.Failed(result.report(), ADMISSION, reason));
      assertThat(stagesOf(result)).containsExactly(ADMISSION);
      assertNothingCalledOrRecorded(result);
    }

    @Test
    @DisplayName("전처리에서 거절하면 모델을 호출하지 않고 기록 없이 거절 사유를 돌려주며 자리를 돌려준다")
    void 전처리_거절은_기록하지_않는다() {
      VisionAnalysisResult result = analyze(new byte[] {1, 2, 3, 4});

      assertThat(result)
          .isEqualTo(
              new VisionAnalysisResult.Failed(
                  result.report(), PREPROCESS, VisionFailureReason.UNSUPPORTED_FORMAT));
      assertNothingCalledOrRecorded(result);
      assertThat(pipeline.admission.heldSlots()).isZero();
    }

    @Test
    @DisplayName("모델로 보내는 사진은 다시 인코딩한 JPEG다")
    void 다시_인코딩한_사진만_모델로_보낸다() {
      byte[] upload = jpeg(400, 200);
      pipeline.reader.reads(GLENALLACHIE);

      VisionAnalysisResult result = analyze(upload);

      byte[] sent = pipeline.reader.photos().getFirst().data();
      assertThat(sent).isNotEqualTo(upload);
      assertThat(pipeline.storage.find(savedAnalysis(result).getPhotoObjectKey()))
          .hasValueSatisfying(stored -> assertThat(stored).isEqualTo(sent));
    }
  }

  @Nested
  @DisplayName("기록 저장")
  class Recording {

    @Test
    @DisplayName("사진 업로드에 실패하면 기록 없이 기록 단계 실패를 돌려준다")
    void 업로드_실패를_돌려준다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.storage.failStore();

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result)
          .isEqualTo(
              new VisionAnalysisResult.Failed(
                  result.report(), VisionStage.RECORD, VisionFailureReason.PHOTO_STORAGE_FAILED));
      assertThat(pipeline.analyses.findAll()).isEmpty();
    }

    @Test
    @DisplayName("사진을 올린 뒤 기록 저장에 실패하면 올린 사진을 지우고 저장 실패를 돌려준다")
    void 기록_저장에_실패하면_사진을_지운다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.analyses.failOnSave();

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result)
          .isEqualTo(
              new VisionAnalysisResult.Failed(
                  result.report(), VisionStage.RECORD, VisionFailureReason.RECORD_FAILED));
      assertThat(pipeline.storage.count()).isZero();
    }

    @Test
    @DisplayName("올린 사진을 지우는 데도 실패하면 사진은 남지만 원래의 저장 실패를 돌려준다")
    void 보상_삭제가_실패해도_저장_실패를_돌려준다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.analyses.failOnSave();
      pipeline.storage.failDelete();

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result)
          .isInstanceOfSatisfying(
              VisionAnalysisResult.Failed.class,
              failed -> assertThat(failed.reason()).isEqualTo(VisionFailureReason.RECORD_FAILED));
      assertThat(pipeline.storage.count()).isEqualTo(1);
    }
  }

  @Nested
  @DisplayName("기록 저장 실패의 사진 처리")
  class RecordingFailures {

    @Test
    @DisplayName("저장 트랜잭션을 시작하지 못하면 기록이 없는 것이 확실하므로 올린 사진을 지운다")
    void 트랜잭션_시작_실패는_사진을_지운다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.transactionManager.failBegin();

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result)
          .isEqualTo(
              new VisionAnalysisResult.Failed(
                  result.report(), VisionStage.RECORD, VisionFailureReason.RECORD_FAILED));
      assertThat(pipeline.storage.count()).isZero();
    }

    @Test
    @DisplayName("커밋 결과를 알 수 없으면 기록이 남았을 수 있으므로 사진을 지우지 않는다")
    void 커밋_결과_불명은_사진을_남긴다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.transactionManager.failCommit();

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result)
          .isInstanceOfSatisfying(
              VisionAnalysisResult.Failed.class,
              failed -> assertThat(failed.reason()).isEqualTo(VisionFailureReason.RECORD_FAILED));
      assertThat(pipeline.storage.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("커밋 단계에서 DataAccessException이 나도 저장 콜백은 마쳤으므로 사진을 지우지 않는다")
    void 커밋_단계의_DataAccessException은_사진을_남긴다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.transactionManager.failCommitWith(
          new DataAccessResourceFailureException("커밋 응답 유실을 주입했습니다"));

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result)
          .isInstanceOfSatisfying(
              VisionAnalysisResult.Failed.class,
              failed -> assertThat(failed.reason()).isEqualTo(VisionFailureReason.RECORD_FAILED));
      assertThat(pipeline.storage.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("기록 값을 만들다 실패하면 사진을 올리기 전에 끝나 객체가 남지 않는다")
    void 변환_실패는_업로드_전에_끝난다() {
      pipeline.reader.reads(GLENALLACHIE, new ModelUsage(Long.MAX_VALUE, 0));

      assertThatThrownBy(() -> analyze(jpeg(400, 200))).isInstanceOf(ArithmeticException.class);
      assertThat(pipeline.storage.count()).isZero();
      assertThat(pipeline.admission.heldSlots()).isZero();
    }
  }

  @Nested
  @DisplayName("자리 반납 실패")
  class ReleaseFailures {

    @Test
    @DisplayName("반납에 실패해도 저장한 분석 결과를 돌려준다")
    void 반납_실패가_성공_결과를_덮지_않는다() {
      pipeline.reader.reads(GLENALLACHIE);
      pipeline.catalog.respond(GLENALLACHIE_8, List.of(EIGHT));
      pipeline.admission.failRelease();

      VisionAnalysisResult result = analyze(jpeg(400, 200));

      assertThat(result).isInstanceOf(VisionAnalysisResult.Matched.class);
      assertThat(savedAnalysis(result).getOutcome()).isEqualTo(VisionOutcome.MATCHED);
    }

    @Test
    @DisplayName("분석이 예외로 끝나고 반납도 실패하면 원래 예외를 돌려준다")
    void 반납_실패가_원래_예외를_덮지_않는다() {
      IllegalStateException original = new IllegalStateException("판정 구현 오류");
      pipeline.gate.throwing(original);
      pipeline.admission.failRelease();

      assertThatThrownBy(() -> analyze(jpeg(400, 200))).isSameAs(original);
    }
  }

  private VisionAnalysisResult analyze(byte[] photo) {
    return pipeline.service.analyze(new VisionAnalysisRequest(ADMIN_ID, photo));
  }

  private VisionAnalysis savedAnalysis(VisionAnalysisResult result) {
    assertThat(result.report().analysisId()).isNotNull();
    return pipeline.analyses.findById(result.report().analysisId()).orElseThrow();
  }

  private void assertNothingCalledOrRecorded(VisionAnalysisResult result) {
    assertThat(result.report().analysisId()).isNull();
    assertThat(pipeline.gate.callCount()).isZero();
    assertThat(pipeline.reader.callCount()).isZero();
    assertThat(pipeline.analyses.findAll()).isEmpty();
    assertThat(pipeline.storage.count()).isZero();
  }

  private static List<VisionStage> stagesOf(VisionAnalysisResult result) {
    return result.report().stages().stream().map(StageRecord::stage).toList();
  }

  private static StageOutcome outcomeOf(VisionAnalysisResult result, VisionStage stage) {
    return result.report().stages().stream()
        .filter(record -> record.stage() == stage)
        .findFirst()
        .orElseThrow()
        .outcome();
  }
}
