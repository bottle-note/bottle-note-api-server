package app.bottlenote.vision.fixture;

import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.CandidatePick;
import app.bottlenote.vision.domain.CandidatePicker;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.NormalizedPhoto;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 후보 고르기 포트의 테스트 더블. 정한 결과를 돌려주고 받은 후보 목록을 기록한다. 기본은 공급자 미설정과 같은 판정 불가다. */
public class FakeCandidatePicker implements CandidatePicker {
  public static final ModelUsage USAGE = new ModelUsage(50, 3);

  private final List<List<CandidateAlcohol>> requests = new ArrayList<>();
  private CandidatePick pick = new CandidatePick.Unavailable("NOT_CONFIGURED", ModelUsage.none());

  @Override
  public CandidatePick pick(
      NormalizedPhoto photo, List<CandidateAlcohol> candidates, Runnable beforeSend) {
    if (!(pick instanceof CandidatePick.Unavailable failure
        && "NOT_CONFIGURED".equals(failure.cause()))) {
      beforeSend.run();
    }
    requests.add(List.copyOf(candidates));
    return pick;
  }

  /** 주어진 주류를 고르고 확률을 돌려준다. */
  public void picks(Long choice, Map<Long, Double> probabilities) {
    this.pick = new CandidatePick.Picked(choice, 0.0, 0.0, probabilities, USAGE);
  }

  public void answersNone() {
    this.pick = new CandidatePick.Picked(null, 0.9, 0.05, Map.of(), USAGE);
  }

  public void fails(String cause) {
    this.pick = new CandidatePick.Unavailable(cause, ModelUsage.none());
  }

  public List<List<CandidateAlcohol>> requests() {
    return List.copyOf(requests);
  }
}
