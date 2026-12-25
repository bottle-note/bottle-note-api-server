package app.bottlenote.vision.fixture;

import app.bottlenote.vision.domain.UserAnalysisAdmission;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataAccessResourceFailureException;

public class FakeUserAnalysisAdmission implements UserAnalysisAdmission {
  private final Set<Reservation> pending = new HashSet<>();
  private final Set<Reservation> used = new HashSet<>();
  private boolean failCharge;
  private boolean loseChargeResponse;
  private boolean failRefund;
  private boolean failQuota;

  public void failQuota() {
    failQuota = true;
  }

  @Override
  public Reservation reserve(long userId) {
    var token = new Reservation(userId, UUID.randomUUID().toString(), Long.MAX_VALUE);
    pending.add(token);
    return token;
  }

  @Override
  public void charge(Reservation reservation) {
    if (failCharge) throw new DataAccessResourceFailureException("차감 실패");
    if (!pending.remove(reservation)) throw new IllegalStateException("예약이 없거나 중복 차감했습니다");
    used.add(reservation);
    if (loseChargeResponse) throw new DataAccessResourceFailureException("차감 응답 유실");
  }

  @Override
  public boolean active(Reservation reservation) {
    return !failQuota && used.contains(reservation);
  }

  @Override
  public void refundUnsent(Reservation reservation) {
    if (failRefund) throw new DataAccessResourceFailureException("복구 실패");
    used.remove(reservation);
  }

  @Override
  public void release(Reservation reservation) {
    pending.remove(reservation);
  }

  @Override
  public Quota quota(long userId) {
    if (failQuota) throw new DataAccessResourceFailureException("조회 실패");
    int charged = (int) used.stream().filter(r -> r.userId() == userId).count();
    int waiting = (int) pending.stream().filter(r -> r.userId() == userId).count();
    return new Quota(
        DAILY_LIMIT, charged, waiting, DAILY_LIMIT - charged - waiting, OffsetDateTime.MAX);
  }

  public void loseChargeResponse() {
    loseChargeResponse = true;
  }

  public void failRefund() {
    failRefund = true;
  }

  public void failCharge() {
    failCharge = true;
  }
}
