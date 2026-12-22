package app.bottlenote.vision.domain;

import java.time.OffsetDateTime;

public interface UserAnalysisAdmission {
  int DAILY_LIMIT = 10;

  record Reservation(long userId, String token, long resetAtMillis) {}

  record Quota(int limit, int used, int pending, int remaining, OffsetDateTime resetsAt) {}

  Reservation reserve(long userId);

  void charge(Reservation reservation);

  void release(Reservation reservation);

  Quota quota(long userId);
}
