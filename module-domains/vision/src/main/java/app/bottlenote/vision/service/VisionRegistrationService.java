package app.bottlenote.vision.service;

import app.bottlenote.common.constant.AuditPrincipalType;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.domain.VisionRegistrationSource;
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
        .map(VisionRegistrationSource::from)
        .map(source -> findOrCreate(source, AuditPrincipalType.ADMIN))
        .map(VisionRegistrationItems::from)
        .orElseGet(() -> findExisting(analysisId));
  }

  /**
   * 본인이 올린 분석에 등록을 요청하고 요청 ID를 돌려준다. 잠금 순서와 격리 수준은 {@link #request}와 같다.
   *
   * <p>삭제된 분석은 기존 요청이 있어도 관리자용 재조회 경로로 우회하지 않고 없는 기록으로 응답한다.
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Long requestForUser(long userId, long analysisId) {
    var source =
        visionAnalysisRepository
            .findUserRegistrationSourceForUpdate(userId, analysisId)
            .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
    return findOrCreate(source, AuditPrincipalType.USER).getId();
  }

  private VisionRegistration findOrCreate(
      VisionRegistrationSource source, AuditPrincipalType requester) {
    var existing = visionRegistrationRepository.findByAnalysisIdForUpdate(source.analysisId());
    // 관리자는 분석 결과가 바뀌었어도 기존 접수 건을 다시 조회한다.
    if (requester == AuditPrincipalType.ADMIN && existing.isPresent()) return existing.get();
    if (!source.outcome().allowsRegistrationRequest()) {
      throw new VisionException(VisionExceptionCode.REGISTRATION_NOT_ALLOWED);
    }
    return existing.orElseGet(
        () -> visionRegistrationRepository.save(VisionRegistration.from(source)));
  }

  // 분석 기록을 지운 뒤에도 기존 요청은 돌려준다
  private VisionRegistrationItem findExisting(Long analysisId) {
    return visionRegistrationRepository
        .findByAnalysisId(analysisId)
        .map(VisionRegistrationItems::from)
        .orElseThrow(() -> new VisionException(VisionExceptionCode.ANALYSIS_NOT_FOUND));
  }
}
