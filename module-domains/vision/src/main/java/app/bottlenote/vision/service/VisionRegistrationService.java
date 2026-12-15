package app.bottlenote.vision.service;

import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.dto.response.VisionRegistrationItem;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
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
   * <p>유일 키 위반을 잡아 기존 요청을 다시 읽으므로 트랜잭션 하나로 묶지 않는다. 묶으면 위반 뒤 트랜잭션이 롤백 전용이 된다.
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public VisionRegistrationItem request(Long analysisId) {
    return visionRegistrationRepository
        .findByAnalysisId(analysisId)
        .map(VisionRegistrationService::toItem)
        .orElseGet(() -> create(analysisId));
  }

  private VisionRegistrationItem create(Long analysisId) {
    VisionAnalysis analysis =
        visionAnalysisRepository
            .findById(analysisId)
            .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
    if (!analysis.getOutcome().allowsRegistrationRequest()) {
      throw new VisionException(VisionExceptionCode.REGISTRATION_NOT_ALLOWED);
    }
    try {
      return toItem(visionRegistrationRepository.save(VisionRegistration.from(analysis)));
    } catch (DataIntegrityViolationException e) {
      // 같은 분석에 동시에 요청해 유일 키에 걸리면 먼저 저장된 요청을 돌려준다
      return visionRegistrationRepository
          .findByAnalysisId(analysisId)
          .map(VisionRegistrationService::toItem)
          .orElseThrow(() -> e);
    }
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
