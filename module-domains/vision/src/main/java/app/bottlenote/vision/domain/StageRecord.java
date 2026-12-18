package app.bottlenote.vision.domain;

import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionStage;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Arrays;

/**
 * 단계 하나의 결과와 소요 시간. vision_analyses.stages의 원소와 같은 형태다.
 *
 * <p>이후 버전이 새 단계를 기록한 뒤 이전 버전으로 되돌려도 기록을 읽을 수 있도록, 모르는 단계와 결과 값은 비워서 읽는다.
 */
public record StageRecord(VisionStage stage, StageOutcome outcome, long elapsedMs) {

  @JsonCreator
  static StageRecord read(
      @JsonProperty("stage") String stage,
      @JsonProperty("outcome") String outcome,
      @JsonProperty("elapsedMs") long elapsedMs) {
    return new StageRecord(
        known(VisionStage.class, stage), known(StageOutcome.class, outcome), elapsedMs);
  }

  private static <E extends Enum<E>> E known(Class<E> type, String name) {
    return Arrays.stream(type.getEnumConstants())
        .filter(value -> value.name().equals(name))
        .findFirst()
        .orElse(null);
  }
}
