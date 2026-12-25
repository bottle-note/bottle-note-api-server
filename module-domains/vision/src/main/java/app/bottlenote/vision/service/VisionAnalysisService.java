package app.bottlenote.vision.service;

import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.Admission;
import app.bottlenote.vision.domain.AnalysisAdmission;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.domain.PreprocessResult;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.dto.request.VisionAnalysisRequest;
import app.bottlenote.vision.service.photo.PhotoPreprocessor;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 라벨 사진 분석의 공개 진입점. 한도 확인 뒤 전처리, 라벨 판독(캐시·사진 판정·판독), 매칭(단서·후보·점수화)을 차례로 실행하고 결과를 기록한다.
 *
 * <p>한도 확인과 전처리에서 끝난 분석은 사진이 없거나 모델을 호출하지 않았으므로 기록하지 않는다. Redis와 DB의 인프라 오류는 결과로 바꾸지 않고 예외로 전달한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VisionAnalysisService {
  private final AnalysisAdmission analysisAdmission;
  private final PhotoPreprocessor photoPreprocessor;
  private final LabelReadingStage labelReadingStage;
  private final LabelMatchingStage labelMatchingStage;
  private final CandidatePickStage candidatePickStage;
  private final VisionAnalysisRecordService visionAnalysisRecordService;

  // 모델 응답을 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션 없이 실행하고 기록 저장만 저장소의 트랜잭션을 쓴다
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public VisionAnalysisResult analyze(VisionAnalysisRequest command) {
    AnalysisTrace trace = new AnalysisTrace();
    Admission admission =
        trace.run(
            VisionStage.ADMISSION,
            () -> analysisAdmission.admit(command.adminId()),
            admitted ->
                admitted instanceof Admission.Granted
                    ? StageOutcome.COMPLETED
                    : StageOutcome.FAILED);
    return switch (admission) {
      case Admission.Rejected rejected ->
          new VisionAnalysisResult.Failed(trace.report(), VisionStage.ADMISSION, rejected.reason());
      case Admission.Granted granted -> analyzeAdmitted(command.photo(), granted, trace);
    };
  }

  // 동시 실행 자리는 디코딩부터 기록까지 잡는다. 디코딩도 메모리를 크게 쓰기 때문이다
  private VisionAnalysisResult analyzeAdmitted(
      byte[] upload, Admission.Granted granted, AnalysisTrace trace) {
    try {
      return analyzePhoto(upload, trace, () -> {});
    } finally {
      release(granted);
    }
  }

  VisionAnalysisResult analyzePhoto(byte[] upload, AnalysisTrace trace, Runnable beforeCommit) {
    PreprocessResult preprocessed =
        trace.run(
            VisionStage.PREPROCESS,
            () -> photoPreprocessor.preprocess(upload),
            result ->
                result instanceof PreprocessResult.Accepted
                    ? StageOutcome.COMPLETED
                    : StageOutcome.FAILED);
    return switch (preprocessed) {
      case PreprocessResult.Rejected rejected ->
          new VisionAnalysisResult.Failed(
              trace.report(), VisionStage.PREPROCESS, rejected.reason());
      case PreprocessResult.Accepted accepted -> {
        var result = conclude(accepted.photo(), trace);
        trace.start(VisionStage.RECORD);
        yield visionAnalysisRecordService.record(
            accepted.photo(), result, beforeCommit, trace.session());
      }
    };
  }

  // 반납 실패가 커밋한 결과나 원래 예외를 덮지 않게 한다. 남은 자리는 임대 시간이 지나면 풀린다
  private void release(Admission.Granted granted) {
    try {
      analysisAdmission.release(granted);
    } catch (DataAccessException e) {
      log.warn("[Vision] 동시 실행 자리를 반납하지 못했습니다 cause={}", e.getClass().getSimpleName());
    }
  }

  private VisionAnalysisResult conclude(NormalizedPhoto photo, AnalysisTrace trace) {
    trace.photo(photo.fingerprint());
    return switch (labelReadingStage.read(photo, trace)) {
      case LabelReadingStage.Result.Stopped stopped -> unrecognized(stopped.outcome(), null, trace);
      case LabelReadingStage.Result.Failed failed ->
          new VisionAnalysisResult.Failed(
              trace.report(), VisionStage.LABEL_READING, failed.failure().reason());
      case LabelReadingStage.Result.Read read ->
          matchReadable(photo, read.reading().label(), trace);
    };
  }

  private VisionAnalysisResult matchReadable(
      NormalizedPhoto photo, BottleLabel label, AnalysisTrace trace) {
    if (!label.bottle()) {
      return unrecognized(VisionOutcome.NOT_BOTTLE, label, trace);
    }
    if (!label.labelLegible()) {
      return unrecognized(VisionOutcome.UNREADABLE, label, trace);
    }
    VisionAnalysisResult matched = labelMatchingStage.match(label, trace);
    if (!(matched instanceof VisionAnalysisResult.Candidates candidates)) {
      return matched;
    }
    // 고르기 단계 기록이 보고서에 들어가도록 순서를 바꾼 뒤 결과를 다시 만든다
    List<CandidateAlcohol> reordered =
        candidatePickStage.reorder(photo, candidates.candidates(), trace);
    return new VisionAnalysisResult.Candidates(trace.report(), label, reordered);
  }

  private static VisionAnalysisResult unrecognized(
      VisionOutcome outcome, BottleLabel label, AnalysisTrace trace) {
    return outcome == VisionOutcome.NOT_BOTTLE
        ? new VisionAnalysisResult.NotBottle(trace.report(), label)
        : new VisionAnalysisResult.Unreadable(trace.report(), label);
  }
}
