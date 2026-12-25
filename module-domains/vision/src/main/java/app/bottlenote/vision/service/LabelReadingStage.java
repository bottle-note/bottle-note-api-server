package app.bottlenote.vision.service;

import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.LabelCacheKey;
import app.bottlenote.vision.domain.LabelReader;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.LabelReadingCache;
import app.bottlenote.vision.domain.LlmExchange;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.domain.PhotoGate;
import app.bottlenote.vision.domain.PhotoGateVerdict;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * 판독 캐시 조회, 사진 판정, 라벨 판독 단계. 캐시에 결과가 있으면 모델을 호출하지 않는다.
 *
 * <p>기록 모드(RECORD)에서는 판정을 기록만 하고 분석을 멈추지 않으므로 판정과 판독을 동시에 불러 판정을 기다리는 시간을 없앤다. 문지기 모드(GATE)에서는 판정을
 * 먼저 부르고 기준값 이상이면 판독 없이 끝낸다.
 */
@Component
class LabelReadingStage {
  // Executor 빈으로 등록하면 Spring Boot가 기본 비동기 실행기를 만들지 않으므로 이 단계 안에 둔다.
  // 모델 응답을 기다리는 일이라 가상 스레드로 실행하며 동시 분석 수는 기존 한도가 막는다
  private static final Executor PHOTO_GATE_THREADS =
      Executors.newThreadPerTaskExecutor(
          Thread.ofVirtual().name("vision-photo-gate-", 0).factory());

  private final LabelReadingCache labelReadingCache;
  private final LabelReadingCache streamCache;
  private final PhotoGate photoGate;
  private final LabelReader labelReader;
  private final VisionProperties properties;
  private final Executor photoGateExecutor;

  @Autowired
  LabelReadingStage(
      LabelReadingCache labelReadingCache,
      PhotoGate photoGate,
      LabelReader labelReader,
      VisionProperties properties,
      @Qualifier("streamLabelReadingCache") LabelReadingCache streamCache) {
    this(labelReadingCache, photoGate, labelReader, properties, PHOTO_GATE_THREADS, streamCache);
  }

  LabelReadingStage(
      LabelReadingCache labelReadingCache,
      PhotoGate photoGate,
      LabelReader labelReader,
      VisionProperties properties,
      Executor photoGateExecutor) {
    this(
        labelReadingCache,
        photoGate,
        labelReader,
        properties,
        photoGateExecutor,
        labelReadingCache);
  }

  private LabelReadingStage(
      LabelReadingCache labelReadingCache,
      PhotoGate photoGate,
      LabelReader labelReader,
      VisionProperties properties,
      Executor photoGateExecutor,
      LabelReadingCache streamCache) {
    this.streamCache = new BestEffortLabelReadingCache(streamCache);
    this.labelReadingCache = labelReadingCache;
    this.photoGate = photoGate;
    this.labelReader = labelReader;
    this.properties = properties;
    this.photoGateExecutor = photoGateExecutor;
  }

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
            () -> cache(trace).find(key),
            found -> found.isPresent() ? StageOutcome.HIT : StageOutcome.MISS);
    if (cached.isPresent()) {
      trace.labelRead(cached.get(), true);
      return new Result.Read(cached.get());
    }
    // 스트림은 라벨 판독 결과의 bottle과 labelLegible로 사진을 판정한다.
    if (trace.session().streaming()) return readLabel(photo, key, trace);
    if (!properties.photoGate().gating()) {
      return readWithGateAlongside(photo, key, trace);
    }
    Optional<VisionOutcome> stop = judge(photo, trace);
    if (stop.isPresent()) {
      return new Result.Stopped(stop.get());
    }
    return readLabel(photo, key, trace);
  }

  private LabelReadingCache cache(AnalysisTrace trace) {
    return trace.session().streaming() ? streamCache : labelReadingCache;
  }

  private Optional<VisionOutcome> judge(NormalizedPhoto photo, AnalysisTrace trace) {
    PhotoGateVerdict verdict =
        trace.run(VisionStage.PHOTO_GATE, () -> judgePhoto(photo, trace), this::gateOutcome);
    trace.gate(verdict);
    trace.llm(VisionStage.PHOTO_GATE, verdict.exchange(), verdict.usage());
    return stopOutcome(verdict);
  }

  private PhotoGateVerdict judgePhoto(NormalizedPhoto photo, AnalysisTrace trace) {
    return trace
        .session()
        .callModel(() -> photoGate.judge(photo.toInputImage(), trace.beforeSend()));
  }

  private LabelReading readPhoto(NormalizedPhoto photo, AnalysisTrace trace) {
    return trace
        .session()
        .callModel(() -> labelReader.read(photo.toInputImage(), trace.beforeSend()));
  }

  private StageOutcome gateOutcome(PhotoGateVerdict verdict) {
    if (stopOutcome(verdict).isPresent()) {
      return StageOutcome.STOPPED;
    }
    return verdict instanceof PhotoGateVerdict.Judged
        ? StageOutcome.COMPLETED
        : StageOutcome.FAILED;
  }

  private Result readWithGateAlongside(
      NormalizedPhoto photo, LabelCacheKey key, AnalysisTrace trace) {
    // 병렬 경로도 호출 스레드에서 판독 시작을 한 번만 알린다.
    trace.start(VisionStage.LABEL_READING);
    CompletableFuture<Timed<PhotoGateVerdict>> gate =
        CompletableFuture.supplyAsync(
            withCallerContext(() -> Timed.of(() -> judgePhoto(photo, trace))), photoGateExecutor);
    Timed<LabelReading> reading;
    try {
      reading = Timed.of(() -> readPhoto(photo, trace));
    } catch (RuntimeException | Error failure) {
      // 병렬 판정이 끝나기 전에 예약을 반납하지 않는다.
      gate.handle((result, error) -> null).join();
      throw failure;
    }
    Timed<PhotoGateVerdict> verdict = await(gate);

    // 화면과 기록이 같은 순서로 보이도록 판정을 먼저 기록한다
    trace.record(VisionStage.PHOTO_GATE, gateOutcome(verdict.value()), verdict.elapsedMs());
    trace.gate(verdict.value());
    trace.llm(VisionStage.PHOTO_GATE, verdict.value().exchange(), verdict.value().usage());
    trace.record(VisionStage.LABEL_READING, readingOutcome(reading.value()), reading.elapsedMs());
    return toResult(reading.value(), key, trace);
  }

  // 판정이 예외로 끝나면 차례로 부를 때처럼 그 예외를 그대로 던진다
  private static <T> T await(CompletableFuture<T> future) {
    try {
      return future.join();
    } catch (CompletionException e) {
      if (e.getCause() instanceof RuntimeException runtime) {
        throw runtime;
      }
      if (e.getCause() instanceof Error error) {
        throw error;
      }
      throw e;
    }
  }

  // 판정 스레드의 로그에도 요청의 추적 값이 남도록 MDC를 옮긴다
  private static <T> Supplier<T> withCallerContext(Supplier<T> work) {
    Map<String, String> context = MDC.getCopyOfContextMap();
    return () -> {
      Map<String, String> previous = MDC.getCopyOfContextMap();
      if (context == null) {
        MDC.clear();
      } else {
        MDC.setContextMap(context);
      }
      try {
        return work.get();
      } finally {
        if (previous == null) {
          MDC.clear();
        } else {
          MDC.setContextMap(previous);
        }
      }
    };
  }

  private static ModelUsage usageOf(LabelReading reading) {
    return switch (reading) {
      case LabelReading.Read read -> read.usage();
      case LabelReading.Failed failed -> failed.usage();
    };
  }

  private static LlmExchange exchangeOf(LabelReading reading) {
    return switch (reading) {
      case LabelReading.Read read -> read.exchange();
      case LabelReading.Failed failed -> failed.exchange();
    };
  }

  private static StageOutcome readingOutcome(LabelReading reading) {
    return reading instanceof LabelReading.Read ? StageOutcome.COMPLETED : StageOutcome.FAILED;
  }

  private record Timed<T>(T value, long elapsedMs) {
    static <T> Timed<T> of(Supplier<T> work) {
      long started = System.nanoTime();
      T value = work.get();
      return new Timed<>(value, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
    }
  }

  /** 기준값을 정하기 전에는 판정을 기록만 하고 판정 실패와 함께 항상 라벨 판독으로 넘긴다. */
  private Optional<VisionOutcome> stopOutcome(PhotoGateVerdict verdict) {
    Double threshold = properties.photoGate().rejectThreshold();
    if (!properties.photoGate().gating()
        || threshold == null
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
            () -> readPhoto(photo, trace),
            LabelReadingStage::readingOutcome);
    return toResult(reading, key, trace);
  }

  private Result toResult(LabelReading reading, LabelCacheKey key, AnalysisTrace trace) {
    trace.session().check();
    trace.llm(VisionStage.LABEL_READING, exchangeOf(reading), usageOf(reading));
    return switch (reading) {
      case LabelReading.Failed failed -> {
        trace.labelReadFailed(failed);
        yield new Result.Failed(failed);
      }
      case LabelReading.Read read -> {
        cache(trace).save(key, read);
        trace.labelRead(read, false);
        yield new Result.Read(read);
      }
    };
  }
}
