package app.bottlenote.vision.service;

import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.dto.response.VisionRegistrationItem;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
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
   * <p>분석 행을 먼저 잠그고 등록 요청을 잠금 읽기로 다시 확인한다. 같은 분석의 요청이 겹쳐도 뒤의 요청이 앞의 요청을 보고 같은 요청을 돌려받는다. 분석 기록 삭제도
   * 같은 행을 잠그므로 삭제가 요청이 쓰는 사진을 지우지 않는다.
   *
   * <p>호출자 트랜잭션 없이 호출하는 것을 전제로 한다. 없는 등록 행을 잠금 읽기할 때 갭 잠금으로 교착하지 않도록 READ_COMMITTED로 실행한다.
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public VisionRegistrationItem request(Long analysisId) {
    return visionAnalysisRepository
        .findByIdForUpdate(analysisId)
        .map(this::findOrCreate)
        .orElseGet(() -> findExisting(analysisId));
  }

  // 삭제된 분석은 관리자용 재조회 경로로 우회하지 않는다.
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Long requestForUser(long userId, long analysisId) {
    var analysis =
        visionAnalysisRepository
            .findByIdForUpdate(analysisId)
            .filter(row -> row.belongsToUser(userId) && row.getOutcome() != VisionOutcome.FAILED)
            .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
    if (!analysis.getOutcome().allowsRegistrationRequest()) {
      throw new VisionException(VisionExceptionCode.REGISTRATION_NOT_ALLOWED);
    }
    return findOrCreate(analysis).id();
  }

  private VisionRegistrationItem findOrCreate(VisionAnalysis analysis) {
    return visionRegistrationRepository
        .findByAnalysisIdForUpdate(analysis.getId())
        .map(VisionRegistrationItems::from)
        .orElseGet(
            () ->
                VisionRegistrationItems.from(
                    visionRegistrationRepository.save(newRegistration(analysis))));
  }

  // 분석 기록을 지운 뒤에도 기존 요청은 돌려준다
  private VisionRegistrationItem findExisting(Long analysisId) {
    return visionRegistrationRepository
        .findByAnalysisId(analysisId)
        .map(VisionRegistrationItems::from)
        .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
  }

  private static VisionRegistration newRegistration(VisionAnalysis analysis) {
    if (!analysis.getOutcome().allowsRegistrationRequest()) {
      throw new VisionException(VisionExceptionCode.REGISTRATION_NOT_ALLOWED);
    }
    return VisionRegistration.from(analysis);
  }
}
