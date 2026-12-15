package app.bottlenote.vision.service;

import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.LabelCacheKey;
import app.bottlenote.vision.domain.LabelReader;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.LabelReadingCache;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.domain.PhotoGate;
import app.bottlenote.vision.domain.PhotoGateVerdict;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 판독 캐시 조회, 사진 판정, 라벨 판독 단계. 캐시에 결과가 있으면 모델을 호출하지 않는다. */
@Component
@RequiredArgsConstructor
class LabelReadingStage {
  private final LabelReadingCache labelReadingCache;
  private final PhotoGate photoGate;
  private final LabelReader labelReader;
  private final VisionProperties properties;

  sealed interface Result {
    record Read(LabelReading.Read reading) implements Result {}

    record Stopped(VisionOutcome outcome) implements Result {}

    record Failed(LabelReading.Failed failure) implements Result {}
  }

  Result read(NormalizedPhoto photo, AnalysisTrace trace) {
    LabelCacheKey key =
        new LabelCacheKey(photo.fingerprint(), labelReader.model(), labelReader.promptVersion());
    Optional<LabelReading.Read> cached =
        trace.run(
            VisionStage.LABEL_CACHE,
            () -> labelReadingCache.find(key),
            found -> found.isPresent() ? StageOutcome.HIT : StageOutcome.MISS);
    if (cached.isPresent()) {
      trace.labelRead(cached.get(), true);
      return new Result.Read(cached.get());
    }
    Optional<VisionOutcome> stop = judge(photo, trace);
    if (stop.isPresent()) {
      return new Result.Stopped(stop.get());
    }
    return readLabel(photo, key, trace);
  }

  private Optional<VisionOutcome> judge(NormalizedPhoto photo, AnalysisTrace trace) {
    PhotoGateVerdict verdict =
        trace.run(
            VisionStage.PHOTO_GATE,
            () -> photoGate.judge(photo.toInputImage()),
            judged ->
                stopOutcome(judged).isPresent()
                    ? StageOutcome.STOPPED
                    : judged instanceof PhotoGateVerdict.Judged
                        ? StageOutcome.COMPLETED
                        : StageOutcome.FAILED);
    trace.gate(verdict);
    return stopOutcome(verdict);
  }

  /** 기준값을 정하기 전에는 판정을 기록만 하고 판정 실패와 함께 항상 라벨 판독으로 넘긴다. */
  private Optional<VisionOutcome> stopOutcome(PhotoGateVerdict verdict) {
    Double threshold = properties.photoGate().rejectThreshold();
    if (threshold == null
        || !(verdict instanceof PhotoGateVerdict.Judged judged)
        || judged.probability() < threshold) {
      return Optional.empty();
    }
    return judged.choice().stopOutcome();
  }

  private Result readLabel(NormalizedPhoto photo, LabelCacheKey key, AnalysisTrace trace) {
    LabelReading reading =
        trace.run(
            VisionStage.LABEL_READING,
            () -> labelReader.read(photo.toInputImage()),
            read ->
                read instanceof LabelReading.Read ? StageOutcome.COMPLETED : StageOutcome.FAILED);
    return switch (reading) {
      case LabelReading.Failed failed -> {
        trace.labelReadFailed(failed);
        yield new Result.Failed(failed);
      }
      case LabelReading.Read read -> {
        labelReadingCache.save(key, read);
        trace.labelRead(read, false);
        yield new Result.Read(read);
      }
    };
  }
}
