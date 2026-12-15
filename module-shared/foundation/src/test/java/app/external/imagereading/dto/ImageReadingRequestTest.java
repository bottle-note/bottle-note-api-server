package app.external.imagereading.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.media.InputImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("ImageReadingRequest 단위 테스트")
class ImageReadingRequestTest {

  @Test
  @DisplayName("요청을 만든 뒤 원본 스키마의 안쪽 Map과 List를 바꿔도 요청의 스키마는 변하지 않는다")
  void 원본_스키마를_바꿔도_요청은_변하지_않는다() {
    List<Object> required = new ArrayList<>(List.of("name"));
    Map<String, Object> nameProperty = new LinkedHashMap<>(Map.of("type", "string"));
    Map<String, Object> properties = new LinkedHashMap<>(Map.of("name", nameProperty));
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("type", "object");
    schema.put("properties", properties);
    schema.put("required", required);

    ImageReadingRequest request = request(schema);
    required.add("age");
    nameProperty.put("type", "integer");
    properties.put("age", Map.of("type", "integer"));
    schema.put("additionalProperties", false);

    assertThat(request.schema())
        .isEqualTo(
            Map.of(
                "type", "object",
                "properties", Map.of("name", Map.of("type", "string")),
                "required", List.of("name")));
  }

  @Test
  @DisplayName("요청이 보관한 스키마는 안쪽 Map과 List까지 바꿀 수 없다")
  @SuppressWarnings("unchecked")
  void 보관한_스키마는_안쪽까지_바꿀_수_없다() {
    ImageReadingRequest request =
        request(
            Map.of(
                "properties", Map.of("name", Map.of("type", "string")),
                "required", List.of("name")));

    Map<String, Object> properties = (Map<String, Object>) request.schema().get("properties");
    List<Object> required = (List<Object>) request.schema().get("required");

    assertThatThrownBy(() -> properties.put("age", Map.of()))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> required.add("age")).isInstanceOf(UnsupportedOperationException.class);
  }

  private static ImageReadingRequest request(Map<String, Object> schema) {
    return new ImageReadingRequest(
        "라벨을 읽어라", InputImage.jpeg(new byte[] {(byte) 0xFF, (byte) 0xD8}), "bottle_label", schema);
  }
}
