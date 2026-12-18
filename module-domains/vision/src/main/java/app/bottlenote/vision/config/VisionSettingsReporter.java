package app.bottlenote.vision.config;

import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 기동할 때 사진 판정 모드와 Decision 공급자를 로그로 남긴다. 설정이 빠져 판정이 조용히 실패하는 일을 운영 로그에서 바로 보이게 한다. */
@Slf4j
@Component
public class VisionSettingsReporter {
  // 이미지를 받지 않는 공급자. 이 공급자로는 사진 판정이 항상 실패한다
  private static final List<String> TEXT_ONLY_PROVIDERS = List.of("jev");

  private final VisionProperties properties;
  private final String decisionProvider;

  public VisionSettingsReporter(
      VisionProperties properties, @Value("${decision.provider:jev}") String decisionProvider) {
    this.properties = properties;
    this.decisionProvider = decisionProvider;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void report() {
    log.info("[Vision] {}", summary());
    warnings().forEach(warning -> log.warn("[Vision] {}", warning));
  }

  String summary() {
    VisionProperties.PhotoGate gate = properties.photoGate();
    return "사진 판정 mode=%s, reject-threshold=%s, decision.provider=%s"
        .formatted(gate.mode(), gate.rejectThreshold(), decisionProvider);
  }

  List<String> warnings() {
    List<String> warnings = new ArrayList<>();
    if (TEXT_ONLY_PROVIDERS.contains(decisionProvider)) {
      warnings.add(
          "decision.provider=%s는 이미지를 받지 않아 사진 판정이 항상 실패합니다. 판정을 쓰려면 openai로 설정합니다."
              .formatted(decisionProvider));
    }
    VisionProperties.PhotoGate gate = properties.photoGate();
    if (!gate.gating() && gate.rejectThreshold() != null) {
      warnings.add(
          "photo-gate.mode가 RECORD라서 reject-threshold=%s는 쓰지 않습니다."
              .formatted(gate.rejectThreshold()));
    }
    return warnings;
  }
}
