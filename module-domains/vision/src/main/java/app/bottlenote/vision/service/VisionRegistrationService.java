package app.bottlenote.vision.service;

import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.dto.response.VisionRegistrationItem;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 주류를 찾지 못한 분석을 근거로 주류 등록을 요청한다. 분석 한 건에 요청은 하나다. */
@Service
@RequiredArgsConstructor
public class VisionRegistrationService {
  private final VisionAnalysisRepository visionAnalysisRepository;
  private final VisionRegistrationRepository visionRegistrationRepository;

  /**
   * 같은 분석에 이미 요청이 있으면 그 요청을 돌려준다. 요청 가능 여부는 저장된 결과 종류로 판단한다.
   *
   * <p>분석 행을 잠그고 만든다. 분석 기록 삭제도 같은 행을 잠그므로, 삭제가 요청이 쓰는 사진을 지우거나 이미 지운 사진으로 요청을 만들지 않는다.
   */
  @Transactional
  public VisionRegistrationItem request(Long analysisId) {
    return visionRegistrationRepository
        .findByAnalysisId(analysisId)
        .map(VisionRegistrationService::toItem)
        .orElseGet(() -> create(analysisId));
  }

  private VisionRegistrationItem create(Long analysisId) {
    VisionAnalysis analysis =
        visionAnalysisRepository
            .findByIdForUpdate(analysisId)
            .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
    // 잠금을 기다리는 동안 같은 분석의 다른 요청이 먼저 만들어졌을 수 있다
    return visionRegistrationRepository
        .findByAnalysisId(analysisId)
        .map(VisionRegistrationService::toItem)
        .orElseGet(() -> toItem(visionRegistrationRepository.save(newRegistration(analysis))));
  }

  private static VisionRegistration newRegistration(VisionAnalysis analysis) {
    if (!analysis.getOutcome().allowsRegistrationRequest()) {
      throw new VisionException(VisionExceptionCode.REGISTRATION_NOT_ALLOWED);
    }
    return VisionRegistration.from(analysis);
  }

  private static VisionRegistrationItem toItem(VisionRegistration registration) {
    return new VisionRegistrationItem(
        registration.getId(),
        registration.getAnalysisId(),
        registration.getLabel(),
        registration.getPhotoObjectKey(),
        registration.getCreateAt());
  }
}
