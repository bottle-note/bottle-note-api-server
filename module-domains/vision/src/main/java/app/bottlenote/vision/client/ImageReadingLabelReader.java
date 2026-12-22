package app.bottlenote.vision.client;

import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.LabelReader;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.LlmExchange;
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
    return read(photo, () -> {});
  }

  @Override
  public LabelReading read(InputImage photo, Runnable beforeSend) {
    ImageReadingResult result =
        imageReadingClient.read(
            new ImageReadingRequest(instructions, photo, SCHEMA_NAME, SCHEMA), beforeSend);
    return switch (result) {
      case ImageReadingResult.Failure failure ->
          new LabelReading.Failed(
              VisionFailureReason.from(failure.type()),
              failure.message(),
              null,
              ModelUsage.none(),
              exchange(
                  null,
                  null,
                  failure.type().name()
                      + (failure.message() == null ? "" : ": " + failure.message())));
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
    ModelUsage usage =
        new ModelUsage(success.usage().inputTokens(), success.usage().outputTokens());
    try {
      JsonNode output = objectMapper.readTree(success.outputJson());
      if (!BottleLabelJson.hasLabelShape(output)) {
        return invalidOutput(success, usage);
      }
      return new LabelReading.Read(
          objectMapper.treeToValue(output, BottleLabel.class),
          success.model(),
          usage,
          exchange(success.model(), success.outputJson(), null));
    } catch (JsonProcessingException e) {
      return invalidOutput(success, usage);
    }
  }

  // 출력이 라벨 형식이 아니어도 공급자는 응답했으므로 응답 모델과 사용량은 실패 값에 담는다
  private LabelReading invalidOutput(ImageReadingResult.Success success, ModelUsage usage) {
    return new LabelReading.Failed(
        VisionFailureReason.INVALID_LABEL_OUTPUT,
        "판독 결과가 라벨 형식이 아닙니다",
        success.model(),
        usage,
        exchange(success.model(), success.outputJson(), "INVALID_LABEL_OUTPUT"));
  }

  private LlmExchange exchange(String model, String output, String failure) {
    return new LlmExchange(
        model, promptVersion, instructions, null, null, null, null, output, failure);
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
    BottleLabelJson.REQUIRED_BOOLEANS.forEach(
        name -> properties.put(name, Map.of("type", "boolean")));
    BottleLabelJson.REQUIRED_STRINGS.forEach(
        name -> properties.put(name, Map.of("type", "string")));
    BottleLabelJson.LEGACY_OPTIONAL_STRINGS.forEach(
        name -> properties.put(name, Map.of("type", "string")));
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("type", "object");
    schema.put("properties", properties);
    schema.put("required", List.copyOf(properties.keySet()));
    schema.put("additionalProperties", false);
    // Map.copyOf는 JVM마다 순회 순서가 달라 프롬프트 버전이 Pod마다 달라진다
    return Collections.unmodifiableMap(schema);
  }
}
