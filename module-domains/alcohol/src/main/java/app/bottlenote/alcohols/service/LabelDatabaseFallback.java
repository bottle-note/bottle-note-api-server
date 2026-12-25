package app.bottlenote.alcohols.service;

import app.bottlenote.alcohols.domain.AlcoholLabelCatalogSource;
import app.bottlenote.alcohols.exception.AlcoholException;
import app.bottlenote.alcohols.exception.AlcoholExceptionCode;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Pod의 DB 연결을 보호한다. 사용자별 한도와 전체 동시 분석 수는 Redis에서 별도로 제한한다. */
@Slf4j
@RequiredArgsConstructor
final class LabelDatabaseFallback {
  private final AlcoholLabelCatalogSource source;
  private final Clock clock;
  private final Duration timeout;
  private final MeterRegistry metrics;
  private final Semaphore slot = new Semaphore(1);
  private int failures;
  private long blockedUntil;

  List<AlcoholLabelCandidateItem> find(AlcoholLabelSearchInfo query) {
    if (!slot.tryAcquire()) {
      count("busy");
      throw unavailable();
    }
    if (clock.millis() < blockedUntil) {
      slot.release();
      count("blocked");
      throw unavailable();
    }
    // 응답 기한이 지나도 JDBC가 실제로 끝날 때까지 다음 조회를 막는다.
    count("sql");
    var task = CompletableFuture.supplyAsync(() -> source.find(query), Thread::startVirtualThread);
    try {
      var result = task.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
      failures = 0;
      return result;
    } catch (ExecutionException | TimeoutException e) {
      if (++failures >= 3) blockedUntil = clock.millis() + Duration.ofSeconds(30).toMillis();
      log.warn(
          "라벨 후보 SQL 조회 실패 failures={} cause={}",
          failures,
          e.getCause() == null
              ? e.getClass().getSimpleName()
              : e.getCause().getClass().getSimpleName());
      throw unavailable();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw unavailable();
    } finally {
      task.whenComplete((ignored, failure) -> slot.release());
    }
  }

  private void count(String path) {
    metrics.counter("alcohol.label.lookup", "path", path).increment();
  }

  private static AlcoholException unavailable() {
    return new AlcoholException(AlcoholExceptionCode.ALCOHOL_LOOKUP_UNAVAILABLE);
  }
}
