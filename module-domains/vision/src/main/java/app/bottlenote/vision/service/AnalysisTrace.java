package app.bottlenote.vision.service;

import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.AnalysisReport;
import app.bottlenote.vision.domain.CandidatePick;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.PhotoGateVerdict;
import app.bottlenote.vision.domain.StageRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

/** 분석 한 번의 단계 결과와 소요 시간을 모은다. 요청마다 새로 만들며 다른 분석과 공유하지 않는다. */
final class AnalysisTrace {
  private final long startedAt = System.nanoTime();
  private final List<StageRecord> stages = new ArrayList<>();
  private String photoFingerprint;
  private PhotoGateVerdict gate;
  private boolean labelCacheHit;
  private String model;
  private ModelUsage usage = ModelUsage.none();

  /** 단계를 실행하고 결과에서 정한 단계 결과와 소요 시간을 기록한다. */
  <T> T run(VisionStage stage, Supplier<T> work, Function<T, StageOutcome> outcome) {
    long started = System.nanoTime();
    T result = work.get();
    record(stage, outcome.apply(result), elapsedSince(started));
    return result;
  }

  /** 따로 잰 단계 결과를 기록한다. 기록 순서가 단계 목록의 순서다. 분석을 처리하는 스레드에서만 호출한다. */
  void record(VisionStage stage, StageOutcome outcome, long elapsedMs) {
    stages.add(new StageRecord(stage, outcome, elapsedMs));
  }

  void photo(String fingerprint) {
    this.photoFingerprint = fingerprint;
  }

  void candidatePick(CandidatePick pick) {
    this.usage = usage.plus(pick.usage());
  }

  void gate(PhotoGateVerdict verdict) {
    this.gate = verdict;
    this.usage = usage.plus(verdict.usage());
  }

  void labelRead(LabelReading.Read reading, boolean fromCache) {
    this.labelCacheHit = fromCache;
    this.model = reading.model();
    if (!fromCache) {
      this.usage = usage.plus(reading.usage());
    }
  }

  /** 판독은 실패했어도 공급자가 응답했으면 그 모델과 사용량을 기록한다. */
  void labelReadFailed(LabelReading.Failed failed) {
    if (failed.respondedModel() != null) {
      this.model = failed.respondedModel();
    }
    this.usage = usage.plus(failed.usage());
  }

  AnalysisReport report() {
    return new AnalysisReport(
        null, photoFingerprint, gate, labelCacheHit, model, usage, stages, elapsedSince(startedAt));
  }

  private static long elapsedSince(long started) {
    return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
  }
}
