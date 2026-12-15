package app.bottlenote.vision.fixture;

import app.bottlenote.vision.domain.LabelCacheKey;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.LabelReadingCache;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** 판독 캐시 포트의 인메모리 구현. 보관 기간은 재현하지 않는다. */
public class InMemoryLabelReadingCache implements LabelReadingCache {
  private final Map<LabelCacheKey, LabelReading.Read> readings = new HashMap<>();

  @Override
  public Optional<LabelReading.Read> find(LabelCacheKey key) {
    return Optional.ofNullable(readings.get(key));
  }

  @Override
  public void save(LabelCacheKey key, LabelReading.Read reading) {
    readings.put(key, reading);
  }
}
