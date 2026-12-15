package app.bottlenote.vision.service;

import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionPage;
import app.bottlenote.vision.dto.response.VisionAnalysisDetail;
import app.bottlenote.vision.dto.response.VisionAnalysisSummary;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 분석 기록의 목록과 상세 조회. */
@Service
@RequiredArgsConstructor
public class VisionAnalysisQueryService {
  private final VisionAnalysisRepository visionAnalysisRepository;

  @Transactional(readOnly = true)
  public VisionPage<VisionAnalysisSummary> search(int page, int size) {
    return visionAnalysisRepository.findPage(page, size).map(VisionAnalysisSummary::from);
  }

  @Transactional(readOnly = true)
  public VisionAnalysisDetail getDetail(Long analysisId) {
    return visionAnalysisRepository
        .findById(analysisId)
        .map(VisionAnalysisDetail::from)
        .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
  }
}
