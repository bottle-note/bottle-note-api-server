package app.bottlenote.alcohols.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] 라벨 사전 메모리 보호")
class RedisAlcoholLabelCatalogStoreTest {
  @Test
  @DisplayName("교체 비용을 포함해 Redis 또는 RSS가 85% 이상이면 게시를 중단한다")
  void 메모리_상한을_지킨다() {
    Properties stats = new Properties();
    assertThat(RedisAlcoholLabelCatalogStore.canPublish(stats, 1000, 25)).isFalse();
    stats.setProperty("maxmemory", "1000");
    stats.setProperty("used_memory", "799");
    stats.setProperty("used_memory_rss", "799");
    assertThat(RedisAlcoholLabelCatalogStore.canPublish(stats, 1000, 25)).isTrue();
    stats.setProperty("used_memory", "800");
    assertThat(RedisAlcoholLabelCatalogStore.canPublish(stats, 1000, 25)).isFalse();
    stats.setProperty("used_memory", "50");
    stats.setProperty("used_memory_rss", "800");
    assertThat(RedisAlcoholLabelCatalogStore.canPublish(stats, 1000, 25)).isFalse();
  }
}
