package app.bottlenote.vision.client;

import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.LabelReader;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.service.Sha256;
import app.external.imagereading.ImageReadingClient;
import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.imagereading.dto.response.ImageReadingResult;
import app.external.media.InputImage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/** 판독 지시문과 {@link BottleLabel} 출력 스키마로 라벨을 읽는다. */
@Component
public class ImageReadingLabelReader implements LabelReader {
  static final String SCHEMA_NAME = "bottle_label";
  private static final List<String> REQUIRED_BOOLEANS = List.of("bottle", "labelLegible");
  private static final List<String> REQUIRED_STRINGS =
      List.of("englishName", "koreanName", "visibleText");
  // 출력 스키마에서는 필수지만 이전 형식의 판독에는 없을 수 있다
  private static final List<String> LEGACY_OPTIONAL_STRINGS =
      List.of("caskText", "editionText", "vintageText");
  static final Map<String, Object> SCHEMA = bottleLabelSchema();

  private final ImageReadingClient imageReadingClient;
  private final ObjectMapper objectMapper;
  private final String instructions;
  private final String promptVersion;

  public ImageReadingLabelReader(
      ImageReadingClient imageReadingClient,
      ObjectMapper objectMapper,
      @Value("classpath:vision/prompts/bottle-label.txt") Resource instructions) {
    this.imageReadingClient = imageReadingClient;
    this.objectMapper = objectMapper;
    this.instructions = Prompts.read(instructions);
    this.promptVersion = promptVersion(this.instructions, objectMapper);
  }

  @Override
  public LabelReading read(InputImage photo) {
    ImageReadingResult result =
        imageReadingClient.read(new ImageReadingRequest(instructions, photo, SCHEMA_NAME, SCHEMA));
    return switch (result) {
      case ImageReadingResult.Failure failure ->
          new LabelReading.Failed(VisionFailureReason.from(failure.type()), failure.message());
      case ImageReadingResult.Success success -> parse(success);
    };
  }

  @Override
  public String model() {
    return imageReadingClient.modelIdentifier();
  }

  @Override
  public String promptVersion() {
    return promptVersion;
  }

  private LabelReading parse(ImageReadingResult.Success success) {
    try {
      JsonNode output = objectMapper.readTree(success.outputJson());
      if (!hasLabelShape(output)) {
        return invalidOutput();
      }
      BottleLabel label = objectMapper.treeToValue(output, BottleLabel.class);
      ModelUsage usage =
          new ModelUsage(success.usage().inputTokens(), success.usage().outputTokens());
      return new LabelReading.Read(label, success.model(), usage);
    } catch (JsonProcessingException e) {
      return invalidOutput();
    }
  }

  // Jackson은 빠진 불리언을 채우거나 숫자·문자열을 불리언으로 바꾸므로 매핑 전에 노드 타입을 직접 확인한다
  private static boolean hasLabelShape(JsonNode output) {
    return output != null
        && output.isObject()
        && REQUIRED_BOOLEANS.stream().allMatch(name -> output.path(name).isBoolean())
        && REQUIRED_STRINGS.stream().allMatch(name -> output.path(name).isTextual())
        && LEGACY_OPTIONAL_STRINGS.stream()
            .map(output::path)
            .allMatch(node -> node.isMissingNode() || node.isNull() || node.isTextual());
  }

  private static LabelReading invalidOutput() {
    return new LabelReading.Failed(VisionFailureReason.INVALID_LABEL_OUTPUT, "판독 결과가 라벨 형식이 아닙니다");
  }

  private static String promptVersion(String instructions, ObjectMapper objectMapper) {
    try {
      String source = instructions + objectMapper.writeValueAsString(SCHEMA);
      return Sha256.hex(source.getBytes(StandardCharsets.UTF_8)).substring(0, 16);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("출력 스키마를 직렬화할 수 없습니다", e);
    }
  }

  private static Map<String, Object> bottleLabelSchema() {
    Map<String, Object> properties = new LinkedHashMap<>();
    REQUIRED_BOOLEANS.forEach(name -> properties.put(name, Map.of("type", "boolean")));
    REQUIRED_STRINGS.forEach(name -> properties.put(name, Map.of("type", "string")));
    LEGACY_OPTIONAL_STRINGS.forEach(name -> properties.put(name, Map.of("type", "string")));
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("type", "object");
    schema.put("properties", properties);
    schema.put("required", List.copyOf(properties.keySet()));
    schema.put("additionalProperties", false);
    // Map.copyOf는 JVM마다 순회 순서가 달라 프롬프트 버전이 Pod마다 달라진다
    return Collections.unmodifiableMap(schema);
  }
}
