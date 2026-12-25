package app.bottlenote.vision.service;

import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.AnalysisReport;
import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.domain.PhotoGateVerdict;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.domain.VisionPhotoStorage;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 분석 기록과 사진 객체의 수명을 함께 관리한다.
 *
 * <p>사진 객체는 기록 저장에 성공한 뒤에만 남기고, 기록 삭제가 커밋된 뒤에만 지운다. 등록 요청이 같은 사진 key를 쓰면 지우지 않는다.
 */
@Slf4j
@Service
public class VisionAnalysisRecordService {
  private final VisionPhotoStorage visionPhotoStorage;
  private final VisionAnalysisRepository visionAnalysisRepository;
  private final VisionRegistrationRepository visionRegistrationRepository;
  private final TransactionTemplate newTransaction;

  public VisionAnalysisRecordService(
      VisionPhotoStorage visionPhotoStorage,
      VisionAnalysisRepository visionAnalysisRepository,
      VisionRegistrationRepository visionRegistrationRepository,
      PlatformTransactionManager transactionManager) {
    this.visionPhotoStorage = visionPhotoStorage;
    this.visionAnalysisRepository = visionAnalysisRepository;
    this.visionRegistrationRepository = visionRegistrationRepository;
    // 호출한 쪽에 트랜잭션이 있어도 기록을 먼저 커밋하거나 롤백해야 사진을 남길지 지울지 정할 수 있다
    this.newTransaction = new TransactionTemplate(transactionManager);
    this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  /**
   * 사진을 올리고 분석 기록을 저장한 뒤 기록 ID를 붙인 결과를 돌려준다.
   *
   * <p>사진 key 없이 만들 수 있는 값은 업로드 전에 만든다. 올린 사진은 기록이 없는 것이 확실할 때만 지운다. 저장 트랜잭션을 시작하지 못했거나, 저장 콜백 안에서
   * 실패해 롤백을 마쳤거나, 롤백이 확정된 경우다. 콜백을 마친 뒤 커밋 단계에서 나온 예외는 종류와 관계없이 기록이 남았을 수 있으므로 사진을 남기고 key를 로그로
   * 남긴다.
   */
  VisionAnalysisResult record(
      NormalizedPhoto photo,
      VisionAnalysisResult result,
      Runnable beforeCommit,
      VisionAnalysisSession session) {
    session.check();
    VisionAnalysis.VisionAnalysisBuilder draft = toDraft(photo, result);
    Optional<String> photoKey = visionPhotoStorage.store(photo);
    if (photoKey.isEmpty()) {
      return failed(result.report(), VisionFailureReason.PHOTO_STORAGE_FAILED);
    }
    VisionAnalysis analysis = draft.photoObjectKey(photoKey.get()).build();
    Optional<Long> savedId;
    try {
      savedId =
          newTransaction.execute(
              status -> {
                session.check();
                var id = saveOrRollback(analysis, status);
                if (id.isPresent() && !(result instanceof VisionAnalysisResult.Failed)) {
                  beforeCommit.run();
                }
                session.check();
                return id;
              });
    } catch (VisionException failure) {
      // 차감 실패나 기한 초과로 저장을 롤백했으므로 임시 사진을 정리한다.
      visionPhotoStorage.delete(photoKey.get());
      throw failure;
    } catch (CannotCreateTransactionException | UnexpectedRollbackException e) {
      savedId = Optional.empty();
    } catch (TransactionException | DataAccessException e) {
      log.warn(
          "[Vision] 분석 기록의 커밋 결과를 알 수 없어 사진을 남깁니다 key={}, cause={}",
          photoKey.get(),
          e.getClass().getSimpleName());
      return failed(result.report(), VisionFailureReason.RECORD_FAILED);
    }
    if (savedId.isPresent()) {
      return result.withAnalysisId(savedId.get());
    }
    visionPhotoStorage.delete(photoKey.get());
    return failed(result.report(), VisionFailureReason.RECORD_FAILED);
  }

  // 콜백 안의 저장 실패는 롤백을 표시하고 값으로 돌려줘 커밋 단계의 예외와 구분한다
  private Optional<Long> saveOrRollback(VisionAnalysis analysis, TransactionStatus status) {
    try {
      return Optional.of(visionAnalysisRepository.save(analysis).getId());
    } catch (DataAccessException e) {
      log.warn("[Vision] 분석 기록을 저장하지 못해 사진을 지웁니다 cause={}", e.getClass().getSimpleName());
      status.setRollbackOnly();
      return Optional.empty();
    }
  }

  /**
   * 분석 기록을 지운다. 행을 잠근 트랜잭션에서 기록을 지우고 같은 사진 key를 쓰는 등록 요청이 있는지 확인한 뒤, 커밋이 끝나면 아무도 쓰지 않는 사진만 지운다.
   *
   * <p>사진 삭제에 실패하면 기록 삭제는 그대로 두고 남은 객체의 key를 로그로 남긴다.
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void delete(Long analysisId) {
    newTransaction
        .execute(status -> deleteRecord(analysisId))
        .ifPresent(visionPhotoStorage::delete);
  }

  // 등록 요청 생성도 같은 행을 잠그므로 요청 확인과 기록 삭제 사이에 요청이 끼어들지 않는다
  private Optional<String> deleteRecord(Long analysisId) {
    VisionAnalysis analysis =
        visionAnalysisRepository
            .findByIdForUpdate(analysisId)
            .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
    visionAnalysisRepository.delete(analysis);
    String photoKey = analysis.getPhotoObjectKey();
    return visionRegistrationRepository.existsByPhotoObjectKey(photoKey)
        ? Optional.empty()
        : Optional.of(photoKey);
  }

  private static VisionAnalysisResult failed(AnalysisReport report, VisionFailureReason reason) {
    return new VisionAnalysisResult.Failed(report, VisionStage.RECORD, reason);
  }

  private static VisionAnalysis.VisionAnalysisBuilder toDraft(
      NormalizedPhoto photo, VisionAnalysisResult result) {
    VisionAnalysis.VisionAnalysisBuilder builder = withReport(result.report());
    builder
        .photoFingerprint(photo.fingerprint())
        .photoBytes(photo.jpeg().length)
        .photoWidth(photo.width())
        .photoHeight(photo.height())
        .outcome(result.outcome());
    return withOutcomeDetails(builder, result);
  }

  private static VisionAnalysis.VisionAnalysisBuilder withReport(AnalysisReport report) {
    VisionAnalysis.VisionAnalysisBuilder builder =
        VisionAnalysis.builder()
            .labelCacheHit(report.labelCacheHit())
            .stages(report.stages())
            .llmCalls(report.llmCalls())
            .model(report.model())
            .inputTokens(Math.toIntExact(report.usage().inputTokens()))
            .outputTokens(Math.toIntExact(report.usage().outputTokens()))
            .elapsedMs(Math.toIntExact(report.elapsedMs()));
    if (report.gate() instanceof PhotoGateVerdict.Judged judged) {
      builder
          .gateChoice(judged.choice())
          .gateConfidence(
              BigDecimal.valueOf(judged.probability()).setScale(4, RoundingMode.HALF_UP));
    }
    return builder;
  }

  private static VisionAnalysis.VisionAnalysisBuilder withOutcomeDetails(
      VisionAnalysis.VisionAnalysisBuilder builder, VisionAnalysisResult result) {
    return switch (result) {
      case VisionAnalysisResult.Matched matched ->
          builder
              .label(matched.label())
              .matchedAlcoholId(matched.alcohol().alcoholId())
              .candidateAlcoholIds(List.of(matched.alcohol().alcoholId()));
      case VisionAnalysisResult.Candidates candidates ->
          builder
              .label(candidates.label())
              .candidateAlcoholIds(
                  candidates.candidates().stream().map(CandidateAlcohol::alcoholId).toList());
      case VisionAnalysisResult.NoMatch noMatch -> builder.label(noMatch.label());
      case VisionAnalysisResult.Unreadable unreadable -> builder.label(unreadable.label());
      case VisionAnalysisResult.NotBottle notBottle -> builder.label(notBottle.label());
      case VisionAnalysisResult.Failed failed ->
          builder.failureStage(failed.stage()).failureReason(failed.reason());
    };
  }
}
