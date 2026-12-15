package app.bottlenote.vision.domain;

import java.util.Optional;

/** 같은 사진의 판독 결과를 Pod 사이에서 공유하는 캐시 포트. 성공한 판독만 저장한다. */
public interface LabelReadingCache {

  Optional<LabelReading.Read> find(LabelCacheKey key);

  void save(LabelCacheKey key, LabelReading.Read reading);
}
