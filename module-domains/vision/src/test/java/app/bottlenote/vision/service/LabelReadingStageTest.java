package app.bottlenote.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.constant.PhotoGateChoice;
import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.LabelReader;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.domain.PhotoGate;
import app.bottlenote.vision.domain.PhotoGateVerdict;
import app.bottlenote.vision.domain.StageRecord;
import app.bottlenote.vision.fixture.InMemoryLabelReadingCache;
import app.external.media.InputImage;
import java.time.Duration;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] [service] 판독 캐시, 사진 판정, 라벨 판독 단계")
class LabelReadingStageTest {
  private static final BottleLabel LABEL =
      new BottleLabel(true, true, "GlenAllachie 8yo", "글렌알라키 8년", "AGED 8", "", "", "");
  private static final NormalizedPhoto PHOTO =
      new NormalizedPhoto("a".repeat(64), new byte[] {1}, 1, 1);

  // 두 호출이 동시에 도착해야 통과하는 장벽. 차례로 부르면 먼저 온 쪽이 시간 안에 풀려나지 못한다
  private final CyclicBarrier bothStarted = new CyclicBarrier(2);

  @Test
  @DisplayName("판정 기준값이 없으면 사진 판정과 라벨 판독을 동시에 부르고 판정, 판독 순서로 기록한다")
  void 기준값이_없으면_판정과_판독을_동시에_부른다() {
    LabelReadingStage stage = stage(null, gateAt(bothStarted), readerAt(bothStarted));
    AnalysisTrace trace = new AnalysisTrace();

    LabelReadingStage.Result result = stage.read(PHOTO, trace);

    assertThat(result).isInstanceOf(LabelReadingStage.Result.Read.class);
    assertThat(trace.report().stages())
        .extracting(StageRecord::stage, StageRecord::outcome)
        .containsExactly(
            tuple(VisionStage.LABEL_CACHE, StageOutcome.MISS),
            tuple(VisionStage.PHOTO_GATE, StageOutcome.COMPLETED),
            tuple(VisionStage.LABEL_READING, StageOutcome.COMPLETED));
    assertThat(trace.report().gate()).isInstanceOf(PhotoGateVerdict.Judged.class);
  }

  @Test
  @DisplayName("동시에 부른 판정이 예외로 끝나면 그 예외를 그대로 던지고 판독 결과를 캐시에 남기지 않는다")
  void 동시에_부른_판정의_예외를_그대로_던진다() {
    IllegalStateException original = new IllegalStateException("판정 구현 오류");
    InMemoryLabelReadingCache cache = new InMemoryLabelReadingCache();
    PhotoGate failing =
        (photo, beforeSend) -> {
          throw original;
        };
    LabelReadingStage stage =
        new LabelReadingStage(
            cache, failing, readerAt(null), properties(null), VisionPipeline.GATE_EXECUTOR);

    assertThatThrownBy(() -> stage.read(PHOTO, new AnalysisTrace())).isSameAs(original);
    // 캐시에 남았다면 두 번째 호출은 판정 없이 캐시 결과를 돌려준다
    assertThatThrownBy(() -> stage.read(PHOTO, new AnalysisTrace())).isSameAs(original);
  }

  @Test
  @DisplayName("판정 기준값이 있으면 판정 결과로 분석을 멈출 수 있어 판정을 먼저 부르고 판독을 부르지 않는다")
  void 기준값이_있으면_판정을_먼저_부른다() {
    PhotoGate rejecting =
        (photo, beforeSend) ->
            new PhotoGateVerdict.Judged(PhotoGateChoice.NO_BOTTLE, 0.99, ModelUsage.none());
    LabelReader reader =
        new LabelReader() {
          @Override
          public LabelReading read(InputImage photo, Runnable beforeSend) {
            throw new AssertionError("판정에서 멈춰야 하므로 판독을 부르지 않는다");
          }

          @Override
          public String model() {
            return "test-model";
          }

          @Override
          public String promptVersion() {
            return "test-prompt";
          }
        };

    LabelReadingStage.Result result =
        stage(0.8, rejecting, reader).read(PHOTO, new AnalysisTrace());

    assertThat(result).isInstanceOf(LabelReadingStage.Result.Stopped.class);
  }

  @Test
  @DisplayName("기록 모드에서는 기준값을 넘는 판정이 나와도 멈추지 않고 판정과 판독을 동시에 부른다")
  void 기록_모드에서는_판정으로_멈추지_않는다() {
    PhotoGate rejecting =
        (photo, beforeSend) -> {
          arrive(bothStarted);
          return new PhotoGateVerdict.Judged(PhotoGateChoice.NO_BOTTLE, 0.99, ModelUsage.none());
        };
    LabelReadingStage stage =
        new LabelReadingStage(
            new InMemoryLabelReadingCache(),
            rejecting,
            readerAt(bothStarted),
            new VisionProperties(
                new VisionProperties.Limits(2, Duration.ofMinutes(2), 100, Duration.ofDays(1)),
                new VisionProperties.LabelCache(Duration.ofDays(7)),
                new VisionProperties.PhotoGate(VisionProperties.PhotoGate.Mode.RECORD, 0.8),
                new VisionProperties.CandidatePick(true)),
            VisionPipeline.GATE_EXECUTOR);

    assertThat(stage.read(PHOTO, new AnalysisTrace()))
        .isInstanceOf(LabelReadingStage.Result.Read.class);
  }

  private static LabelReadingStage stage(Double threshold, PhotoGate gate, LabelReader reader) {
    return new LabelReadingStage(
        new InMemoryLabelReadingCache(),
        gate,
        reader,
        properties(threshold),
        VisionPipeline.GATE_EXECUTOR);
  }

  private static VisionProperties properties(Double threshold) {
    return new VisionProperties(
        new VisionProperties.Limits(2, Duration.ofMinutes(2), 100, Duration.ofDays(1)),
        new VisionProperties.LabelCache(Duration.ofDays(7)),
        threshold == null
            ? VisionProperties.PhotoGate.record()
            : VisionProperties.PhotoGate.gate(threshold),
        new VisionProperties.CandidatePick(true));
  }

  private static PhotoGate gateAt(CyclicBarrier barrier) {
    return (photo, beforeSend) -> {
      arrive(barrier);
      return new PhotoGateVerdict.Judged(PhotoGateChoice.READY, 0.9, ModelUsage.none());
    };
  }

  private static LabelReader readerAt(CyclicBarrier barrier) {
    return new LabelReader() {
      @Override
      public LabelReading read(InputImage photo, Runnable beforeSend) {
        arrive(barrier);
        return new LabelReading.Read(LABEL, "test-model", ModelUsage.none());
      }

      @Override
      public String model() {
        return "test-model";
      }

      @Override
      public String promptVersion() {
        return "test-prompt";
      }
    };
  }

  private static void arrive(CyclicBarrier barrier) {
    if (barrier == null) {
      return;
    }
    try {
      barrier.await(2, TimeUnit.SECONDS);
    } catch (Exception e) {
      throw new AssertionError("판정과 판독이 동시에 실행되지 않았습니다", e);
    }
  }
}
