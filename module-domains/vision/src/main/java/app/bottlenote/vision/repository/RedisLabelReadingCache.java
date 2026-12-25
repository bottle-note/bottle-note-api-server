package app.bottlenote.vision.repository;

import app.bottlenote.vision.client.BottleLabelJson;
import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.domain.LabelCacheKey;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.LabelReadingCache;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/** 판독 결과를 JSON으로 Redis에 보관한다. 읽을 수 없거나 필수 값이 빠진 값은 없는 것으로 보고 다시 판독한다. */
@Slf4j
@Repository
@Primary
public class RedisLabelReadingCache implements LabelReadingCache {
  private static final String KEY_PREFIX = "bn:vision:label:";

  private final StringRedisTemplate redisTemplate;
  private final ObjectMapper objectMapper;
  private final VisionProperties properties;

  public RedisLabelReadingCache(
      StringRedisTemplate redisTemplate, ObjectMapper objectMapper, VisionProperties properties) {
    this.redisTemplate = redisTemplate;
    this.objectMapper = objectMapper;
    this.properties = properties;
  }

  @Override
  public Optional<LabelReading.Read> find(LabelCacheKey key) {
    String value = redisTemplate.opsForValue().get(redisKey(key));
    if (value == null) {
      return Optional.empty();
    }
    try {
      JsonNode reading = objectMapper.readTree(value);
      if (isCompleteReading(reading)) {
        return Optional.of(objectMapper.treeToValue(reading, LabelReading.Read.class));
      }
      log.warn("[Vision] 판독 캐시 값의 형식이 맞지 않아 다시 판독합니다 key={}", redisKey(key));
      return Optional.empty();
    } catch (JsonProcessingException e) {
      log.warn("[Vision] 판독 캐시 값을 읽지 못해 다시 판독합니다 key={}", redisKey(key));
      return Optional.empty();
    }
  }

  @Override
  public void save(LabelCacheKey key, LabelReading.Read reading) {
    try {
      redisTemplate
          .opsForValue()
          .set(
              redisKey(key),
              objectMapper.writeValueAsString(reading),
              properties.labelCache().ttl());
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("판독 결과를 직렬화할 수 없습니다", e);
    }
  }

  // 판독 어댑터와 같은 라벨 검사를 써서 자동 변환된 손상 값이 적중하지 않게 한다
  private static boolean isCompleteReading(JsonNode reading) {
    JsonNode usage = reading.path("usage");
    return reading.isObject()
        && BottleLabelJson.hasLabelShape(reading.path("label"))
        && reading.path("model").isTextual()
        && usage.path("inputTokens").isIntegralNumber()
        && usage.path("outputTokens").isIntegralNumber();
  }

  private static String redisKey(LabelCacheKey key) {
    return KEY_PREFIX + key.photoFingerprint() + ":" + key.model() + ":" + key.promptVersion();
  }
}
