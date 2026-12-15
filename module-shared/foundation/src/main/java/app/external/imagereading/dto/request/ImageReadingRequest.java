package app.external.imagereading.dto.request;

import app.external.media.InputImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 이미지 판독 요청.
 *
 * @param instructions 판독 지시문. 이미지와 함께 사용자 메시지로 보낸다
 * @param image 판독할 이미지
 * @param schemaName 출력 스키마 이름. 영문, 숫자, _, - 로 64자 이하
 * @param schema 출력 JSON 스키마. strict 모드로 적용하며 안쪽 Map과 List까지 불변 스냅샷으로 보관한다
 */
public record ImageReadingRequest(
    String instructions, InputImage image, String schemaName, Map<String, Object> schema) {
  private static final Pattern SCHEMA_NAME = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

  public ImageReadingRequest {
    if (instructions == null || instructions.isBlank()) {
      throw new IllegalArgumentException("instructions는 비어 있을 수 없습니다");
    }
    Objects.requireNonNull(image, "image는 필수입니다");
    if (schemaName == null || !SCHEMA_NAME.matcher(schemaName).matches()) {
      throw new IllegalArgumentException("schemaName은 영문, 숫자, _, - 로 1~64자여야 합니다");
    }
    if (schema == null || schema.isEmpty()) {
      throw new IllegalArgumentException("schema는 비어 있을 수 없습니다");
    }
    schema = immutableMap(schema);
  }

  // 호출 측이 원본 스키마를 바꿔도 요청이 변하지 않도록 안쪽 Map과 List까지 불변 스냅샷으로 복사한다
  private static Map<String, Object> immutableMap(Map<?, ?> source) {
    Map<String, Object> copy = new LinkedHashMap<>();
    source.forEach((key, value) -> copy.put(String.valueOf(key), immutableValue(value)));
    return Collections.unmodifiableMap(copy);
  }

  private static Object immutableValue(Object value) {
    if (value instanceof Map<?, ?> map) {
      return immutableMap(map);
    }
    if (value instanceof Collection<?> collection) {
      List<Object> copy = new ArrayList<>(collection.size());
      collection.forEach(item -> copy.add(immutableValue(item)));
      return Collections.unmodifiableList(copy);
    }
    if (value instanceof Object[] array) {
      return immutableValue(Arrays.asList(array));
    }
    return value;
  }
}
