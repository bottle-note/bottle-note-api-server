package app.bottlenote.alcohols.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.alcohols.domain.AlcoholLabelCatalogSource;
import app.bottlenote.alcohols.domain.AlcoholLabelCatalogStore.Version;
import app.bottlenote.alcohols.exception.AlcoholException;
import app.bottlenote.alcohols.exception.AlcoholExceptionCode;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

@Tag("unit")
@DisplayName("[unit] 라벨 검색 사전")
class AlcoholLabelCatalogTest {
  private static final AlcoholLabelCandidateItem ITEM =
      new AlcoholLabelCandidateItem(1L, "핀라간", "Faß Éire", "05", "Oak", "image");
  private static final AlcoholLabelSearchInfo QUERY = AlcoholLabelSearchInfo.of(List.of("라가"));
  private final Time clock = new Time();
  private final Source source = new Source();
  private final AlcoholLabelCatalog catalog = new AlcoholLabelCatalog(source, clock);

  @Test
  @DisplayName("한글 종성, 대소문자와 악센트, 한 글자, 숙성 연수와 중복 검색어를 처리한다")
  void 부분_일치와_숙성_연수를_확인한다() {
    var other = new AlcoholLabelCandidateItem(2L, "기타", "Fass", "NAS", null);
    var third = new AlcoholLabelCandidateItem(3L, "글렌", "Fass", "15", null);
    var index = index(List.of(ITEM, other, third));
    assertThat(index.find(QUERY)).containsExactly(ITEM);
    assertThat(index.find(AlcoholLabelSearchInfo.of(List.of("EIRE")))).containsExactly(ITEM);
    assertThat(index.find(AlcoholLabelSearchInfo.of(List.of("f"))))
        .containsExactly(ITEM, other, third);
    assertThat(index.find(new AlcoholLabelSearchInfo(List.of("FASS", "eire"), 5)))
        .containsExactly(ITEM, other);
    assertThat(index.find(AlcoholLabelSearchInfo.of(List.of("FaX")))).isEmpty();
    assertThat(index.find(AlcoholLabelSearchInfo.of(List.of("ssfa")))).isEmpty();
  }

  @Test
  @DisplayName("빈 사전, 중복 ID와 이름이 빠진 행을 거절한다")
  void 잘못된_사전을_거절한다() {
    assertThatThrownBy(() -> index(List.of())).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> index(List.of(ITEM, ITEM)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> index(List.of(new AlcoholLabelCandidateItem(1L, null, "A", null, null))))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("원본을 검증하고 15분이 지나거나 무효화하면 오래된 사전을 쓰지 않는다")
  void 오래된_검색_결과를_버린다() {
    var version = new Version("abc", 1, clock.millis());
    var index = index(List.of(ITEM));
    catalog.install(catalog.current(), version, index);
    clock.ms += 899999;
    assertThat(catalog.find(QUERY)).containsExactly(ITEM);
    assertThat(source.queries.get()).isZero();
    clock.ms++;
    assertThat(catalog.find(QUERY)).isEmpty();
    var old = catalog.current();
    catalog.invalidate();
    catalog.install(old, new Version("def", 1, clock.millis()), index);
    assertThat(catalog.find(QUERY)).isEmpty();
    assertThat(source.queries.get()).isEqualTo(2);
  }

  @Test
  @DisplayName("SQL이 연속 세 번 실패하면 30초 후 한 번만 재개하고 성공하면 차단을 해제한다")
  void 조회_실패_후_단계적으로_복구한다() {
    source.failure = true;
    for (int i = 0; i < 3; i++) assertUnavailable();
    clock.ms += 29999;
    assertUnavailable();
    assertThat(source.queries.get()).isEqualTo(3);
    clock.ms++;
    source.failure = false;
    assertThat(catalog.find(QUERY)).isEmpty();
    assertThat(source.queries.get()).isEqualTo(4);
  }

  @Test
  @DisplayName("SQL 응답 기한이 끝나도 실제 쿼리가 끝날 때까지 다음 대체 조회를 거절한다")
  void 지연_중인_조회가_누적되지_않는다() {
    source.hold = new CompletableFuture<>();
    try {
      assertUnavailable();
      assertUnavailable();
      assertThat(source.queries.get()).isOne();
    } finally {
      source.hold.complete(null);
    }
  }

  private AlcoholLabelIndex index(List<AlcoholLabelCandidateItem> rows) {
    return new AlcoholLabelIndex(new AlcoholLabelCatalogSource.Data(true, true, rows));
  }

  private void assertUnavailable() {
    assertThatThrownBy(() -> catalog.find(QUERY))
        .isInstanceOfSatisfying(
            AlcoholException.class,
            e ->
                assertThat(e.getExceptionCode())
                    .isEqualTo(AlcoholExceptionCode.ALCOHOL_LOOKUP_UNAVAILABLE));
  }

  private static class Source implements AlcoholLabelCatalogSource {
    final AtomicInteger queries = new AtomicInteger();
    boolean failure;
    CompletableFuture<Void> hold = CompletableFuture.completedFuture(null);

    @Override
    public Data load(int limit) {
      return new Data(true, true, List.of(ITEM));
    }

    @Override
    public List<AlcoholLabelCandidateItem> find(AlcoholLabelSearchInfo query) {
      queries.incrementAndGet();
      hold.join();
      if (failure) throw new DataAccessResourceFailureException("조회 실패");
      return List.of();
    }
  }

  private static class Time extends Clock {
    long ms = Duration.ofDays(1).toMillis();

    @Override
    public Instant instant() {
      return Instant.ofEpochMilli(ms);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return Clock.fixed(instant(), zone);
    }
  }
}
