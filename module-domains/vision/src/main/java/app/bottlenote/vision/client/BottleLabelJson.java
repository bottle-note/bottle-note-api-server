package app.bottlenote.vision.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * 라벨 판독 JSON의 형식 검사. 공급자 출력을 받을 때와 판독 캐시를 읽을 때 같은 규칙을 쓴다.
 *
 * <p>Jackson은 빠진 불리언을 채우거나 숫자·문자열을 불리언으로 바꾸므로 매핑 전에 노드 타입을 직접 확인한다.
 */
public final class BottleLabelJson {
  static final List<String> REQUIRED_BOOLEANS = List.of("bottle", "labelLegible");
  static final List<String> REQUIRED_STRINGS = List.of("englishName", "koreanName", "visibleText");
  // 출력 스키마에서는 필수지만 이전 형식의 판독에는 없을 수 있다
  static final List<String> LEGACY_OPTIONAL_STRINGS =
      List.of("caskText", "editionText", "vintageText");

  private BottleLabelJson() {}

  public static boolean hasLabelShape(JsonNode label) {
    return label != null
        && label.isObject()
        && REQUIRED_BOOLEANS.stream().allMatch(name -> label.path(name).isBoolean())
        && REQUIRED_STRINGS.stream().allMatch(name -> label.path(name).isTextual())
        && LEGACY_OPTIONAL_STRINGS.stream()
            .map(label::path)
            .allMatch(node -> node.isMissingNode() || node.isNull() || node.isTextual());
  }
}
