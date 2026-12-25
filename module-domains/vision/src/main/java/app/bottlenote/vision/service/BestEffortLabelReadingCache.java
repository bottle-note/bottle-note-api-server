package app.bottlenote.vision.service;

import app.bottlenote.vision.domain.LabelCacheKey;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.LabelReadingCache;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;

/** 스트림에서 판독 캐시 저장소의 장애만 허용한다. 사용량 예약 및 차감은 별도 경로에서 검증한다. */
@Slf4j
record BestEffortLabelReadingCache(LabelReadingCache delegate) implements LabelReadingCache {
  @Override
  public Optional<LabelReading.Read> find(LabelCacheKey key) {
    try {
      return delegate.find(key);
    } catch (DataAccessException e) {
      log.warn("[Vision] 판독 캐시 조회 실패 cause={}", e.getClass().getSimpleName());
      return Optional.empty();
    }
  }

  @Override
  public void save(LabelCacheKey key, LabelReading.Read read) {
    try {
      delegate.save(key, read);
    } catch (DataAccessException e) {
      log.warn("[Vision] 판독 캐시 저장 실패 cause={}", e.getClass().getSimpleName());
    }
  }
}
