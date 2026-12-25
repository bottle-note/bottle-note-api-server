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
    return analyze(userId, photo, VisionAnalysisSession.unlimited());
  }

  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public Analysis analyze(long userId, byte[] photo, VisionAnalysisSession session) {
    session.check();
    try (Charge charge = new Charge(reserve(userId), session)) {
      var result =
          analysisService.analyzePhoto(
              photo, new AnalysisTrace(charge::beforeSend, session), charge::beforeCommit);
      if (result instanceof VisionAnalysisResult.Failed) {
        return new Analysis(result, charge.state == State.MODEL_SENT, null);
      }
      charge.state = State.COMPLETED;
      session.settled(true);
      session.check();
      return new Analysis(result, true, quotaAfterSuccess(userId));
    }
  }

  private Reservation reserve(long userId) {
    try {
      return admission.reserve(userId);
    } catch (DataAccessException e) {
      throw unavailable(e);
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

  private static VisionException unavailable(RuntimeException e) {
    log.warn("[Vision] 사용자 한도 확인 실패 cause={}", e.getClass().getSimpleName());
    return new VisionException(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
  }

  private enum State {
    RESERVED,
    CHARGING,
    MODEL_SENT,
    COMPLETED
  }

  // 병렬 판정과 판독은 최초 전송 직전의 확정 결과를 공유한다.
  @RequiredArgsConstructor
  private final class Charge implements AutoCloseable {
    private final Reservation reservation;
    private final VisionAnalysisSession session;
    private State state = State.RESERVED;

    synchronized void beforeSend() {
      session.check();
      if (state == State.MODEL_SENT) {
        if (session.streaming()) {
          try {
            if (!admission.active(reservation))
              throw new VisionException(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
          } catch (DataAccessException e) {
            throw unavailable(e);
          }
          session.check();
        }
        return;
      }
      confirm();
      session.sending();
      state = State.MODEL_SENT;
    }

    void beforeCommit() {
      if (state != State.MODEL_SENT) confirm();
    }

    private void confirm() {
      if (state != State.RESERVED)
        throw new VisionException(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
      session.charging();
      state = State.CHARGING;
      try {
        admission.charge(reservation);
      } catch (VisionException e) {
        throw e;
      } catch (RuntimeException e) {
        // 차감 클라이언트의 예외도 DB 커밋 결과 불명과 구분해야 임시 사진을 정리할 수 있다.
        throw unavailable(e);
      }
    }

    @Override
    public void close() {
      try {
        // Redis 차감 응답을 잃었거나 DB 커밋이 실패해도 이 예약만 복구한다.
        if (state == State.CHARGING) {
          admission.refundUnsent(reservation);
          session.settled(false);
        }
      } catch (DataAccessException e) {
        log.error(
            "[Vision] 미전송 분석 차감 취소 실패 userId={} cause={}",
            reservation.userId(),
            e.getClass().getSimpleName());
        throw new VisionException(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
      } finally {
        try {
          admission.release(reservation);
        } catch (DataAccessException e) {
          log.warn("[Vision] 사용자 분석 슬롯 반납 실패 cause={}", e.getClass().getSimpleName());
        }
      }
    }
  }
}
