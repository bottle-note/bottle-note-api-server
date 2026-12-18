package app.bottlenote.vision.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] [config] vision 기동 설정 보고")
class VisionSettingsReporterTest {

  @Test
  @DisplayName("기동할 때 판정 모드와 기준값, Decision 공급자를 요약한다")
  void 판정_모드와_공급자를_요약한다() {
    VisionSettingsReporter reporter =
        new VisionSettingsReporter(properties(VisionProperties.PhotoGate.gate(0.8)), "openai");

    assertThat(reporter.summary())
        .isEqualTo("사진 판정 mode=GATE, reject-threshold=0.8, decision.provider=openai");
    assertThat(reporter.warnings()).isEmpty();
  }

  @Test
  @DisplayName("이미지를 받지 않는 공급자거나 기록 모드에 기준값이 있으면 경고한다")
  void 잘못된_조합을_경고한다() {
    VisionSettingsReporter textOnly =
        new VisionSettingsReporter(properties(VisionProperties.PhotoGate.record()), "jev");
    VisionSettingsReporter unusedThreshold =
        new VisionSettingsReporter(
            properties(new VisionProperties.PhotoGate(VisionProperties.PhotoGate.Mode.RECORD, 0.8)),
            "openai");

    assertThat(textOnly.warnings()).singleElement().asString().contains("decision.provider=jev");
    assertThat(unusedThreshold.warnings())
        .singleElement()
        .asString()
        .contains("reject-threshold=0.8는 쓰지 않습니다");
  }

  private static VisionProperties properties(VisionProperties.PhotoGate gate) {
    return new VisionProperties(
        new VisionProperties.Limits(2, Duration.ofMinutes(2), 100, Duration.ofDays(1)),
        new VisionProperties.LabelCache(Duration.ofDays(7)),
        gate,
        new VisionProperties.CandidatePick(true));
  }
}
