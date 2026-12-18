package app.bottlenote.vision.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

@Tag("unit")
@DisplayName("[unit] [config] vision 설정")
class VisionPropertiesTest {

  @Test
  @DisplayName("값이 없으면 파일럿 기준 기본값을 쓰고 사진 판정 기준값은 비워 둔다")
  void 기본값을_쓴다() {
    VisionProperties properties = bind(Map.of("bottlenote.vision.photo-gate.reject-threshold", ""));

    assertThat(properties.limits().maxConcurrentAnalyses()).isEqualTo(2);
    assertThat(properties.limits().analysisLease()).isEqualTo(Duration.ofMinutes(2));
    assertThat(properties.limits().analysesPerAdmin()).isEqualTo(100);
    assertThat(properties.limits().adminWindow()).isEqualTo(Duration.ofDays(1));
    assertThat(properties.labelCache().ttl()).isEqualTo(Duration.ofDays(7));
    assertThat(properties.photoGate().rejectThreshold()).isNull();
    assertThat(properties.photoGate().mode()).isEqualTo(VisionProperties.PhotoGate.Mode.RECORD);
  }

  @Test
  @DisplayName("문지기 모드는 기준값이 있어야 기동하고 기록 모드는 기준값 없이 기동한다")
  void 문지기_모드는_기준값이_필요하다() {
    assertThatThrownBy(() -> bind(Map.of("bottlenote.vision.photo-gate.mode", "GATE")))
        .isInstanceOf(BindException.class);

    VisionProperties gate =
        bind(
            Map.of(
                "bottlenote.vision.photo-gate.mode", "GATE",
                "bottlenote.vision.photo-gate.reject-threshold", "0.8"));
    assertThat(gate.photoGate().mode()).isEqualTo(VisionProperties.PhotoGate.Mode.GATE);
    assertThat(gate.photoGate().rejectThreshold()).isEqualTo(0.8);
    assertThat(bind(Map.of("bottlenote.vision.photo-gate.mode", "RECORD")).photoGate().mode())
        .isEqualTo(VisionProperties.PhotoGate.Mode.RECORD);
  }

  @Test
  @DisplayName("설정한 한도와 기준값을 읽는다")
  void 설정값을_읽는다() {
    VisionProperties properties =
        bind(
            Map.of(
                "bottlenote.vision.limits.max-concurrent-analyses", "4",
                "bottlenote.vision.label-cache.ttl", "30d",
                "bottlenote.vision.photo-gate.reject-threshold", "0.85"));

    assertThat(properties.limits().maxConcurrentAnalyses()).isEqualTo(4);
    assertThat(properties.labelCache().ttl()).isEqualTo(Duration.ofDays(30));
    assertThat(properties.photoGate().rejectThreshold()).isEqualTo(0.85);
  }

  @Test
  @DisplayName("기준값이 0 이하이거나 1을 넘으면 기동하지 않는다")
  void 범위를_벗어난_기준값을_거부한다() {
    for (String threshold : new String[] {"0", "1.01", "NaN", "Infinity"}) {
      assertThatThrownBy(
              () -> bind(Map.of("bottlenote.vision.photo-gate.reject-threshold", threshold)))
          .isInstanceOf(BindException.class);
    }
    assertThat(
            bind(Map.of("bottlenote.vision.photo-gate.reject-threshold", "1"))
                .photoGate()
                .rejectThreshold())
        .isEqualTo(1.0);
  }

  @Test
  @DisplayName("Redis 만료를 밀리초로 걸므로 1ms보다 짧은 기간은 기동하지 않고 1ms는 받는다")
  void 밀리초_미만의_기간을_거부한다() {
    assertThatThrownBy(() -> bind(Map.of("bottlenote.vision.limits.admin-window", "500us")))
        .isInstanceOf(BindException.class);
    assertThatThrownBy(() -> bind(Map.of("bottlenote.vision.limits.analysis-lease", "0ms")))
        .isInstanceOf(BindException.class);
    assertThat(bind(Map.of("bottlenote.vision.limits.admin-window", "1ms")).limits().adminWindow())
        .isEqualTo(Duration.ofMillis(1));
  }

  @Test
  @DisplayName("임대 시간은 연장 주기를 지킬 수 있도록 1초보다 짧으면 기동하지 않고 1초는 받는다")
  void 임대_시간의_하한은_1초다() {
    assertThatThrownBy(() -> bind(Map.of("bottlenote.vision.limits.analysis-lease", "999ms")))
        .isInstanceOf(BindException.class);
    assertThat(
            bind(Map.of("bottlenote.vision.limits.analysis-lease", "1s")).limits().analysisLease())
        .isEqualTo(Duration.ofSeconds(1));
  }

  private static VisionProperties bind(Map<String, String> values) {
    return new Binder(new MapConfigurationPropertySource(values))
        .bindOrCreate("bottlenote.vision", VisionProperties.class);
  }
}
