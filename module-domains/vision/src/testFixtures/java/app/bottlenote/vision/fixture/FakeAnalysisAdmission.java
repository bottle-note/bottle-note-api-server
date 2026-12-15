package app.bottlenote.vision.fixture;

import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.Admission;
import app.bottlenote.vision.domain.AnalysisAdmission;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataAccessResourceFailureException;

/** 분석 한도 포트의 테스트 더블. 기본은 모두 허용하고 {@link #rejectWith}로 거절을 주입한다. 잡은 자리를 돌려줬는지 기록한다. */
public class FakeAnalysisAdmission implements AnalysisAdmission {
  private final Set<String> heldSlots = new HashSet<>();
  private VisionFailureReason rejection;
  private boolean failRelease;

  @Override
  public Admission admit(Long adminId) {
    if (rejection != null) {
      return new Admission.Rejected(rejection);
    }
    String token = UUID.randomUUID().toString();
    heldSlots.add(token);
    return new Admission.Granted(token);
  }

  @Override
  public void release(Admission.Granted granted) {
    if (failRelease) {
      throw new DataAccessResourceFailureException("자리 반납 실패를 주입했습니다");
    }
    heldSlots.remove(granted.slotToken());
  }

  public void failRelease() {
    this.failRelease = true;
  }

  public void rejectWith(VisionFailureReason reason) {
    this.rejection = reason;
  }

  public int heldSlots() {
    return heldSlots.size();
  }
}
