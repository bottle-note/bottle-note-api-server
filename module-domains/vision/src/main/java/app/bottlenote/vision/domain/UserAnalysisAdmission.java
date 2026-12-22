package app.bottlenote.vision.domain;

import java.time.OffsetDateTime;

public interface UserAnalysisAdmission {
  int DAILY_LIMIT = 10;

  record Reservation(long userId, String token, long resetAtMillis) {}

  record Quota(int limit, int used, int pending, int remaining, OffsetDateTime resetsAt) {}

  Reservation reserve(long userId);

  void charge(Reservation reservation);

  /** 모델 전송 전에 실패하거나 캐시 결과를 저장하지 못한 예약의 차감만 취소한다. */
  void refundUnsent(Reservation reservation);

  void release(Reservation reservation);

  Quota quota(long userId);
}
