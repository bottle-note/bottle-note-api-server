package app.bottlenote.vision.service;

import app.bottlenote.vision.domain.UserAnalysisAdmission;
import app.bottlenote.vision.domain.UserAnalysisAdmission.Quota;
import app.bottlenote.vision.domain.UserAnalysisAdmission.Reservation;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserVisionService {
  private final UserAnalysisAdmission admission;
  private final VisionAnalysisService analysisService;

  public record Analysis(VisionAnalysisResult result, boolean charged, Quota quota) {}

  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public Quota quota(long userId) {
    try {
      return admission.quota(userId);
    } catch (DataAccessException e) {
      throw unavailable(e);
    }
  }

  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public Analysis analyze(long userId, byte[] photo) {
    Reservation reservation;
    try {
      reservation = admission.reserve(userId);
    } catch (DataAccessException e) {
      throw unavailable(e);
    }
    Charge charge = new Charge(reservation);
    try {
      VisionAnalysisResult result =
          analysisService.analyzePhoto(photo, new AnalysisTrace(charge::confirm));
      if (!(result instanceof VisionAnalysisResult.Failed)) {
        charge.confirm();
      }
      return new Analysis(
          result,
          charge.confirmed,
          result instanceof VisionAnalysisResult.Failed ? null : quotaAfterSuccess(userId));
    } finally {
      try {
        admission.release(reservation);
      } catch (DataAccessException e) {
        log.warn("[Vision] 사용자 분석 슬롯 반납 실패 cause={}", e.getClass().getSimpleName());
      }
    }
  }

  // 이미 완료한 분석은 잔여량 조회가 일시적으로 실패해도 반환한다.
  private Quota quotaAfterSuccess(long userId) {
    try {
      return admission.quota(userId);
    } catch (DataAccessException e) {
      log.warn("[Vision] 분석 직후 잔여량 조회 실패 cause={}", e.getClass().getSimpleName());
      return null;
    }
  }

  private static VisionException unavailable(DataAccessException e) {
    log.warn("[Vision] 사용자 한도 확인 실패 cause={}", e.getClass().getSimpleName());
    return new VisionException(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
  }

  // 같은 사진의 병렬 판정과 판독은 최초 전송 직전의 확정 결과를 공유한다.
  @RequiredArgsConstructor
  private final class Charge {
    private final Reservation reservation;
    private boolean confirmed;
    private boolean attempted;

    synchronized void confirm() {
      if (confirmed) return;
      if (attempted) throw new VisionException(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
      attempted = true;
      try {
        admission.charge(reservation);
        confirmed = true;
      } catch (DataAccessException e) {
        throw unavailable(e);
      }
    }
  }
}
