package app.bottlenote.vision.fixture;

import app.bottlenote.vision.constant.PhotoGateChoice;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.PhotoGate;
import app.bottlenote.vision.domain.PhotoGateVerdict;
import app.external.media.InputImage;

/** 사진 판정 포트의 테스트 더블. 정한 판정을 돌려주고 호출 횟수를 센다. 기본은 READY다. */
public class FakePhotoGate implements PhotoGate {
  public static final ModelUsage USAGE = new ModelUsage(30, 5);

  private PhotoGateVerdict verdict = new PhotoGateVerdict.Judged(PhotoGateChoice.READY, 0.9, USAGE);
  private int calls;
  private RuntimeException failure;

  @Override
  public PhotoGateVerdict judge(InputImage photo, Runnable beforeSend) {
    if (!(verdict instanceof PhotoGateVerdict.Unavailable failure
        && "NOT_CONFIGURED".equals(failure.cause()))) {
      beforeSend.run();
    }
    calls++;
    if (failure != null) {
      throw failure;
    }
    return verdict;
  }

  public void judges(PhotoGateChoice choice, double probability) {
    this.verdict = new PhotoGateVerdict.Judged(choice, probability, USAGE);
  }

  /** 계약을 어긴 구현처럼 예외를 던진다. */
  public void throwing(RuntimeException failure) {
    this.failure = failure;
  }

  public void fails(String cause) {
    this.verdict = new PhotoGateVerdict.Unavailable(cause, ModelUsage.none());
  }

  public int callCount() {
    return calls;
  }
}
