package app.bottlenote.vision.service;

import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.LlmCall;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionPage;
import app.bottlenote.vision.dto.response.UserVisionDetailItem;
import app.bottlenote.vision.dto.response.VisionAnalysisDetailItem;
import app.bottlenote.vision.dto.response.VisionAnalysisSummaryItem;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 분석 기록의 목록과 상세 조회. */
@Service
@RequiredArgsConstructor
public class VisionAnalysisQueryService {
  private final VisionAnalysisRepository visionAnalysisRepository;

  /** 본인이 올린 분석만 돌려준다. 타인·관리자의 기록과 실패한 기록은 조회 조건에서 걸러 없는 기록과 같게 응답한다. */
  @Transactional(readOnly = true)
  public UserVisionDetailItem getUserDetail(long userId, long analysisId) {
    return visionAnalysisRepository
        .findUserDetail(userId, analysisId)
        .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
  }

  @Transactional(readOnly = true)
  public VisionPage<VisionAnalysisSummaryItem> search(
      String keyword, VisionOutcome outcome, int page, int size) {
    return visionAnalysisRepository
        .findPage(keyword, outcome, page, size)
        .map(VisionAnalysisQueryService::toSummary);
  }

  @Transactional(readOnly = true)
  public VisionAnalysisDetailItem getDetail(Long analysisId) {
    return visionAnalysisRepository
        .findById(analysisId)
        .map(VisionAnalysisQueryService::toDetail)
        .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
  }

  /** 분석 기록이 남긴 LLM 호출. 이 기능 이전의 기록은 빈 목록이다. */
  @Transactional(readOnly = true)
  public List<LlmCall> getLlmCalls(Long analysisId) {
    return visionAnalysisRepository
        .findById(analysisId)
        .map(
            analysis ->
                analysis.getLlmCalls() == null ? List.<LlmCall>of() : analysis.getLlmCalls())
        .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
  }

  private static VisionAnalysisSummaryItem toSummary(VisionAnalysis analysis) {
    return new VisionAnalysisSummaryItem(
        analysis.getId(),
        analysis.getOutcome(),
        analysis.getFailureStage(),
        analysis.getFailureReason(),
        analysis.getLabel(),
        analysis.getMatchedAlcoholId(),
        analysis.getCandidateAlcoholIds(),
        analysis.getElapsedMs(),
        analysis.getCreateAt());
  }

  private static VisionAnalysisDetailItem toDetail(VisionAnalysis analysis) {
    return new VisionAnalysisDetailItem(
        analysis.getId(),
        analysis.getPhotoFingerprint(),
        analysis.getPhotoObjectKey(),
        analysis.getPhotoBytes(),
        analysis.getPhotoWidth(),
        analysis.getPhotoHeight(),
        analysis.getOutcome(),
        analysis.getFailureStage(),
        analysis.getFailureReason(),
        analysis.getLabel(),
        analysis.getMatchedAlcoholId(),
        analysis.getCandidateAlcoholIds(),
        analysis.getGateChoice(),
        analysis.getGateConfidence(),
        analysis.isLabelCacheHit(),
        analysis.getStages(),
        analysis.getModel(),
        analysis.getInputTokens(),
        analysis.getOutputTokens(),
        analysis.getElapsedMs(),
        analysis.getCreateAt());
  }
}
