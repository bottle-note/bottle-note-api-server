package app.bottlenote.vision.service;

import app.bottlenote.common.file.ServerFileDeleter;
import app.bottlenote.common.file.ServerFileUploader;
import app.bottlenote.common.file.ServerObjectKey;
import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.exception.FileException;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.AnalysisReport;
import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.domain.PhotoGateVerdict;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import app.external.media.InputImage;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 분석 기록과 사진 객체의 수명을 함께 관리한다. 서버 업로드는 리소스 로그를 남기지 않으므로 객체 key의 기록과 삭제를 이 서비스가 맡는다.
 *
 * <p>트랜잭션을 열지 않는다. 사진 객체는 DB 저장이 끝난 뒤에만 남기고, DB 삭제가 끝난 뒤에만 지운다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VisionAnalysisRecordService {
  static final String PHOTO_ROOT_PATH = "vision/analyses";

  private final ServerFileUploader serverFileUploader;
  private final ServerFileDeleter serverFileDeleter;
  private final VisionAnalysisRepository visionAnalysisRepository;
  private final VisionRegistrationRepository visionRegistrationRepository;

  /** 사진을 올리고 분석 기록을 저장한 뒤 기록 ID를 붙인 결과를 돌려준다. 저장에 실패하면 올린 사진을 지우고 실패 결과를 돌려준다. */
  VisionAnalysisResult record(NormalizedPhoto photo, VisionAnalysisResult result) {
    String photoKey;
    try {
      photoKey =
          serverFileUploader
              .upload(new ServerUploadRequest(photo.jpeg(), InputImage.JPEG, PHOTO_ROOT_PATH))
              .key()
              .value();
    } catch (FileException e) {
      log.warn("[Vision] 분석 사진을 올리지 못했습니다 code={}", e.getExceptionCode());
      return failed(result.report(), VisionFailureReason.PHOTO_STORAGE_FAILED);
    }
    try {
      return result.withAnalysisId(
          visionAnalysisRepository.save(toEntity(photo, photoKey, result)).getId());
    } catch (DataAccessException e) {
      log.warn("[Vision] 분석 기록을 저장하지 못했습니다 cause={}", e.getClass().getSimpleName());
      deletePhoto(photoKey);
      return failed(result.report(), VisionFailureReason.RECORD_FAILED);
    }
  }

  /** 분석 기록을 지운다. 같은 사진 key를 쓰는 등록 요청이 있으면 사진 객체는 남긴다. 사진은 기록 삭제가 커밋된 뒤에 지운다. */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void delete(Long analysisId) {
    VisionAnalysis analysis =
        visionAnalysisRepository
            .findById(analysisId)
            .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
    visionAnalysisRepository.delete(analysis);
    if (!visionRegistrationRepository.existsByPhotoObjectKey(analysis.getPhotoObjectKey())) {
      deletePhoto(analysis.getPhotoObjectKey());
    }
  }

  // 기록 쪽은 이미 정리됐으므로 사진 삭제 실패로 요청을 실패시키지 않고, 남은 객체를 찾을 수 있게 key를 남긴다
  private void deletePhoto(String photoKey) {
    try {
      serverFileDeleter.delete(ServerObjectKey.restore(PHOTO_ROOT_PATH, photoKey));
    } catch (FileException e) {
      log.warn("[Vision] 사진 객체를 지우지 못했습니다 key={}, code={}", photoKey, e.getExceptionCode());
    }
  }

  private static VisionAnalysisResult failed(AnalysisReport report, VisionFailureReason reason) {
    return new VisionAnalysisResult.Failed(report, VisionStage.RECORD, reason);
  }

  private static VisionAnalysis toEntity(
      NormalizedPhoto photo, String photoKey, VisionAnalysisResult result) {
    VisionAnalysis.VisionAnalysisBuilder builder = withReport(result.report());
    builder
        .photoFingerprint(photo.fingerprint())
        .photoObjectKey(photoKey)
        .photoBytes(photo.jpeg().length)
        .photoWidth(photo.width())
        .photoHeight(photo.height())
        .outcome(result.outcome());
    return withOutcomeDetails(builder, result).build();
  }

  private static VisionAnalysis.VisionAnalysisBuilder withReport(AnalysisReport report) {
    VisionAnalysis.VisionAnalysisBuilder builder =
        VisionAnalysis.builder()
            .labelCacheHit(report.labelCacheHit())
            .stages(report.stages())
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
