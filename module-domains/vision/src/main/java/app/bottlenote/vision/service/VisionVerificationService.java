package app.bottlenote.vision.service;

import app.bottlenote.alcohols.facade.AlcoholMatchTargetFacade;
import app.bottlenote.vision.constant.VerificationStatus;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionVerification;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자가 분석 결과에 정답을 남긴다. 정답이 쌓이면 정답률과 기준값별 오판 수를 기록만으로 계산할 수 있다.
 *
 * <p>정답 주류는 alcohol의 공개 계약으로 존재만 확인한다. 주류가 나중에 지워져도 기록은 남는다.
 */
@Service
@RequiredArgsConstructor
public class VisionVerificationService {
  private final VisionAnalysisRepository visionAnalysisRepository;
  private final AlcoholMatchTargetFacade alcoholMatchTargetFacade;

  @Transactional
  public VisionVerification verify(
      Long analysisId, VerificationStatus status, Long alcoholId, Long adminId) {
    if (status == VerificationStatus.ALCOHOL && alcoholId == null) {
      throw new VisionException(VisionExceptionCode.VERIFICATION_ALCOHOL_REQUIRED);
    }
    if (status != VerificationStatus.ALCOHOL && alcoholId != null) {
      throw new VisionException(VisionExceptionCode.VERIFICATION_ALCOHOL_NOT_ALLOWED);
    }
    VisionAnalysis analysis = find(analysisId);
    if (alcoholId != null
        && alcoholMatchTargetFacade.findAlcoholTargetsByIds(List.of(alcoholId)).isEmpty()) {
      throw new VisionException(VisionExceptionCode.VERIFICATION_ALCOHOL_NOT_FOUND);
    }
    analysis.verify(status, alcoholId, adminId, LocalDateTime.now());
    return analysis.verification();
  }

  @Transactional
  public void clear(Long analysisId) {
    find(analysisId).clearVerification();
  }

  private VisionAnalysis find(Long analysisId) {
    return visionAnalysisRepository
        .findById(analysisId)
        .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
  }
}
