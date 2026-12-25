package app.bottlenote.alcohols.service;

import app.bottlenote.alcohols.domain.AlcoholLabelCatalogSource;
import app.bottlenote.alcohols.domain.AlcoholLabelCatalogStore;
import app.bottlenote.alcohols.domain.AlcoholLabelCatalogStore.Version;
import app.bottlenote.alcohols.service.AlcoholLabelCatalog.Snapshot;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(name = "alcohol.label-catalog.enabled", havingValue = "true")
public class AlcoholLabelCatalogSync {
  private static final long REFRESH = Duration.ofMinutes(5).toMillis();
  private final AlcoholLabelCatalog catalog;
  private final AlcoholLabelCatalogSource source;
  private final AlcoholLabelCatalogStore store;
  private final Clock clock;
  private boolean dirty;

  @Autowired
  AlcoholLabelCatalogSync(
      AlcoholLabelCatalog catalog,
      AlcoholLabelCatalogSource source,
      AlcoholLabelCatalogStore store) {
    this(catalog, source, store, Clock.systemUTC());
  }

  AlcoholLabelCatalogSync(
      AlcoholLabelCatalog catalog,
      AlcoholLabelCatalogSource source,
      AlcoholLabelCatalogStore store,
      Clock clock) {
    this.catalog = catalog;
    this.source = source;
    this.store = store;
    this.clock = clock;
  }

  public synchronized void invalidate() {
    dirty = true;
    catalog.invalidate();
    try {
      clearIfDirty();
    } catch (DataAccessException e) {
      log.warn("라벨 사전 무효화를 다음 동기화에서 재시도합니다 cause={}", e.getClass().getSimpleName());
    }
  }

  private void clearIfDirty() {
    if (!dirty) return;
    store.invalidate();
    dirty = false;
  }

  // 공유 사전을 지우는 도중에는 교체 대상의 참조를 가져가지 않는다.
  private synchronized Snapshot beginRefresh() {
    clearIfDirty();
    return catalog.current();
  }

  @Scheduled(
      fixedDelay = 5000,
      initialDelayString =
          "${alcohol.label-catalog.initial-delay-ms:#{T(java.util.concurrent.ThreadLocalRandom).current().nextInt(5000)}}")
  public void refresh() {
    try {
      Snapshot previous = beginRefresh();
      if (useShared(previous)) return;
      rebuild(catalog.current());
    } catch (DataAccessException | IllegalArgumentException e) {
      log.warn("라벨 사전 동기화 실패 cause={}", reason(e));
    }
  }

  private boolean useShared(Snapshot previous) {
    try {
      var shared = store.version();
      if (shared.isEmpty()) {
        catalog.invalidate();
        return false;
      }
      Version version = shared.get();
      long age = clock.millis() - version.verifiedAt();
      if (!AlcoholLabelCatalog.usable(age)) return false;
      install(previous, version);
      return age < REFRESH;
    } catch (DataRetrievalFailureException | IllegalArgumentException invalid) {
      log.warn("라벨 사전 검증 실패로 원본을 다시 조회합니다 cause={}", reason(invalid));
      return false;
    }
  }

  private static String reason(RuntimeException error) {
    return error instanceof AlcoholLabelIndex.Invalid
        ? error.getMessage()
        : error.getClass().getSimpleName();
  }

  private void install(Snapshot previous, Version version) {
    if (version.equals(previous.version())) return;
    boolean unchanged =
        previous.version() != null
            && previous.version().digest().equals(version.digest())
            && previous.version().count() == version.count();
    AlcoholLabelIndex index =
        unchanged ? previous.index() : new AlcoholLabelIndex(store.read(version));
    catalog.install(previous, version, index);
  }

  private void rebuild(Snapshot previous) {
    String token = UUID.randomUUID().toString();
    if (!store.acquire(token)) return;
    long verifiedAt = clock.millis();
    var data = source.load(AlcoholLabelIndex.MAX_ROWS + 1);
    var index = new AlcoholLabelIndex(data);
    store
        .publish(token, verifiedAt, data)
        .ifPresent(version -> catalog.install(previous, version, index));
  }
}
