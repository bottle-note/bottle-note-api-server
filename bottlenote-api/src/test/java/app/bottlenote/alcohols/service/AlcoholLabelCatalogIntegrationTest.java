package app.bottlenote.alcohols.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.IntegrationTestSupport;
import app.bottlenote.alcohols.domain.Alcohol;
import app.bottlenote.alcohols.domain.AlcoholLabelCatalogSource;
import app.bottlenote.alcohols.domain.AlcoholLabelCatalogStore;
import app.bottlenote.alcohols.event.payload.AlcoholLabelCatalogChangedEvent;
import app.bottlenote.alcohols.facade.AlcoholLabelCandidateFacade;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.alcohols.fixture.AlcoholTestFactory;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("integration")
@TestPropertySource(
    properties = {
      "alcohol.label-catalog.enabled=true",
      "alcohol.label-catalog.initial-delay-ms=3600000"
    })
@DisplayName("[integration] 사진 검색 사전과 MySQL 조회")
class AlcoholLabelCatalogIntegrationTest extends IntegrationTestSupport {
  @Autowired AlcoholLabelCandidateFacade facade;
  @Autowired AlcoholLabelCatalogSource source;
  @Autowired AlcoholLabelCatalogStore store;
  @Autowired AlcoholLabelCatalogSync sync;
  @Autowired AlcoholLabelCatalog catalog;
  @Autowired AlcoholTestFactory alcohols;
  @Autowired JdbcTemplate jdbc;
  @Autowired StringRedisTemplate redis;
  @Autowired ApplicationEventPublisher publisher;
  @Autowired PlatformTransactionManager transactions;

  @BeforeEach
  void setup() {
    sync.invalidate();
    persist("핀라간", "Finlaggan Faß Éire", "05");
    persist("핀라간 셰리", "Finlaggan Sherry", "12");
    persist("글렌피딕", "Glenfiddich", "NAS");
    persist("글렌피딕 셀렉트", "Glenfiddich Select", null);
    persist("글렌피딕 5년", "Glenfiddich 5", " 5 ");
    long deleted = persist("핀라간 삭제", "Finlaggan Deleted", "05");
    jdbc.update("update alcohols set deleted_at=now() where id=?", deleted);
  }

  @AfterEach
  void clean() {
    sync.invalidate();
  }

  @Test
  @DisplayName("직접 SQL과 두 Pod가 공유하는 사전에서 기존 부분 일치 조회와 같은 후보를 반환한다")
  void SQL과_사전에서_동일한_후보를_조회한다() {
    sync.refresh();
    var before = store.version().orElseThrow();
    assertThat(before.count()).isEqualTo(5);
    var other = new AlcoholLabelCatalog(source);
    new AlcoholLabelCatalogSync(other, source, store).refresh();
    assertThat(other.current().version()).isEqualTo(before);
    assertThat(catalog.current().version()).isEqualTo(before);
    for (var query :
        List.of(
            new AlcoholLabelSearchInfo(List.of("FINLAGGAN", "글렌"), 5),
            new AlcoholLabelSearchInfo(List.of("핀라간"), 12),
            new AlcoholLabelSearchInfo(List.of("fiddich"), 18),
            AlcoholLabelSearchInfo.of(List.of("라가")),
            AlcoholLabelSearchInfo.of(List.of("fass")),
            AlcoholLabelSearchInfo.of(List.of("eire")),
            AlcoholLabelSearchInfo.of(List.of("e")),
            AlcoholLabelSearchInfo.of(List.of("%_'", "삭제")))) {
      var expected = facade.findLabelCandidates(query);
      assertThat(source.find(query)).as("SQL %s", query).isEqualTo(expected);
      assertThat(facade.findFromCatalog(query)).as("게시한 Pod %s", query).isEqualTo(expected);
      assertThat(other.find(query)).as("다른 Pod %s", query).isEqualTo(expected);
    }
  }

  @Test
  @DisplayName("커밋 후에만 사전을 무효화하고 이미 시작한 작업이 이전 버전을 게시하지 못하게 한다")
  void 롤백과_지연된_게시를_구분한다() {
    sync.refresh();
    var transaction = new TransactionTemplate(transactions);
    transaction.executeWithoutResult(
        status -> {
          publisher.publishEvent(new AlcoholLabelCatalogChangedEvent());
          status.setRollbackOnly();
        });
    var original = store.version().orElseThrow();
    var rows = store.read(original);
    assertThat(store.acquire("prior")).isTrue();
    assertThat(store.acquire("concurrent")).isFalse();
    transaction.executeWithoutResult(
        status -> {
          jdbc.update(
              "update alcohols set deleted_at=now() where id=?",
              rows.rows().getFirst().alcoholId());
          publisher.publishEvent(new AlcoholLabelCatalogChangedEvent());
          assertThat(store.version()).isPresent();
        });
    assertThat(store.version()).isEmpty();
    assertThat(catalog.current().index()).isNull();
    assertThat(store.publish("prior", System.currentTimeMillis(), rows)).isEmpty();
    assertThat(facade.findFromCatalog(AlcoholLabelSearchInfo.of(List.of("Eire")))).isEmpty();
    sync.refresh();
    assertThat(store.version().orElseThrow().count()).isEqualTo(4);
  }

  @Test
  @DisplayName("버전 확인은 원본 검증 시각을 보존하고 5분 뒤 원본을 다시 읽으면 같은 본문도 시각을 갱신한다")
  void 같은_사전도_주기적으로_재검증한다() {
    sync.refresh();
    var version = store.version().orElseThrow();
    sync.refresh();
    assertThat(store.version()).contains(version);
    var later = Clock.offset(Clock.systemUTC(), Duration.ofMinutes(5));
    new AlcoholLabelCatalogSync(catalog, source, store, later).refresh();
    var checked = store.version().orElseThrow();
    assertThat(checked.digest()).isEqualTo(version.digest());
    assertThat(checked.verifiedAt()).isGreaterThanOrEqualTo(version.verifiedAt() + 300000L);
    assertThat(store.read(checked).rows()).hasSize(5);
  }

  @Test
  @DisplayName("본문 손상은 체크섬으로 발견하고 정상본의 검증 시각을 연장하지 않는다")
  void 손상된_본문을_거부한다() {
    sync.refresh();
    var original = store.version().orElseThrow();
    redis.opsForHash().put("bn:alcohol:{label-catalog}:v1", "body", "[]");
    assertThatThrownBy(() -> store.read(original))
        .isInstanceOf(DataRetrievalFailureException.class);
    assertThat(store.acquire("busy")).isTrue();
    var other = new AlcoholLabelCatalog(source);
    new AlcoholLabelCatalogSync(other, source, store).refresh();
    assertThat(other.current().index()).isNull();
    sync.refresh();
    assertThat(catalog.current().version()).isEqualTo(original);
  }

  private long persist(String kor, String eng, String age) {
    return alcohols
        .persistAlcohol(Alcohol.builder().korName(kor).engName(eng).age(age).cask("Oak"))
        .getId();
  }
}
