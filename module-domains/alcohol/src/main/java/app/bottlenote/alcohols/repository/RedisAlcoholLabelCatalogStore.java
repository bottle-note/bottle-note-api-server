package app.bottlenote.alcohols.repository;

import app.bottlenote.alcohols.domain.AlcoholLabelCatalogSource.Data;
import app.bottlenote.alcohols.domain.AlcoholLabelCatalogStore;
import app.bottlenote.global.redis.config.LettuceClientSupport;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

@Slf4j
@Repository
public class RedisAlcoholLabelCatalogStore implements AlcoholLabelCatalogStore, DisposableBean {
  private static final String DATA = "bn:alcohol:{label-catalog}:v1";
  private static final String LEASE = DATA + ":writer";
  private static final int MAX_BYTES = 8 * 1024 * 1024;
  private static final DefaultRedisScript<Long> PUBLISH =
      new DefaultRedisScript<>(
          """
      if redis.call('GET', KEYS[2]) ~= ARGV[1] then return 0 end
      redis.call('HSET', KEYS[1], 'version', ARGV[2], 'body', ARGV[3])
      redis.call('DEL', KEYS[2])
      return 1
      """,
          Long.class);
  // 원본이 그대로면 큰 본문을 다시 보내지 않고 검증 시각만 교체한다.
  private static final DefaultRedisScript<Long> REVALIDATE =
      new DefaultRedisScript<>(
          """
      if redis.call('GET', KEYS[2]) ~= ARGV[1] then return 0 end
      if redis.call('HSTRLEN', KEYS[1], 'body') ~= tonumber(ARGV[3]) then return 0 end
      if redis.sha1hex(redis.call('HGET', KEYS[1], 'body')) ~= ARGV[4] then return 0 end
      redis.call('HSET', KEYS[1], 'version', ARGV[2])
      redis.call('DEL', KEYS[2])
      return 1
      """,
          Long.class);
  private static final DefaultRedisScript<String> READ =
      new DefaultRedisScript<>(
          """
      if redis.call('HSTRLEN', KEYS[1], 'body') > tonumber(ARGV[1]) then return nil end
      return redis.call('HGET', KEYS[1], 'body')
      """,
          String.class);
  private final LettuceConnectionFactory factory;
  private final StringRedisTemplate redis;
  private final ObjectMapper mapper;
  private final long rssLimit;

  public RedisAlcoholLabelCatalogStore(
      RedisConnectionFactory connectionFactory,
      ObjectMapper mapper,
      @Value("${alcohol.label-catalog.redis-container-mib:512}") long limitMiB) {
    this.mapper = mapper;
    rssLimit = limitMiB * 1024 * 1024;
    factory = LettuceClientSupport.dedicatedFactory(connectionFactory, Duration.ofMillis(500));
    try {
      LettuceClientSupport.start(factory);
      redis = new StringRedisTemplate(factory);
    } catch (RuntimeException e) {
      factory.destroy();
      throw e;
    }
  }

  @Override
  public Optional<Version> version() {
    String value = redis.<String, String>opsForHash().get(DATA, "version");
    if (value == null) return Optional.empty();
    try {
      Version version = mapper.readValue(value, Version.class);
      if (version == null
          || version.digest() == null
          || !version.digest().matches("[0-9a-f]{64}")
          || version.count() <= 0
          || version.verifiedAt() <= 0) throw invalid();
      return Optional.of(version);
    } catch (JsonProcessingException e) {
      throw invalid();
    }
  }

  @Override
  public Data read(Version expected) {
    String body = redis.execute(READ, List.of(DATA), String.valueOf(MAX_BYTES));
    if (body == null || !DigestUtils.sha256Hex(body).equals(expected.digest())) throw invalid();
    try {
      Data data = mapper.readValue(body, Data.class);
      if (data == null || data.rows() == null || data.rows().size() != expected.count())
        throw invalid();
      return data;
    } catch (JsonProcessingException e) {
      throw invalid();
    }
  }

  @Override
  public boolean acquire(String token) {
    return Boolean.TRUE.equals(
        redis.opsForValue().setIfAbsent(LEASE, token, Duration.ofSeconds(30)));
  }

  @Override
  public Optional<Version> publish(String token, long verifiedAt, Data data) {
    try {
      String body = mapper.writeValueAsString(data);
      int bytes = body.getBytes(StandardCharsets.UTF_8).length;
      if (bytes > MAX_BYTES) throw invalid();
      Version next = new Version(DigestUtils.sha256Hex(body), data.rows().size(), verifiedAt);
      String version = mapper.writeValueAsString(next);
      Long unchanged =
          redis.execute(
              REVALIDATE,
              List.of(DATA, LEASE),
              token,
              version,
              String.valueOf(bytes),
              DigestUtils.sha1Hex(body));
      if (Long.valueOf(1).equals(unchanged)) return Optional.of(next);
      var info = redis.execute((RedisCallback<Properties>) c -> c.serverCommands().info("memory"));
      if (!canPublish(info, rssLimit, bytes)) return Optional.empty();
      Long accepted = redis.execute(PUBLISH, List.of(DATA, LEASE), token, version, body);
      return Long.valueOf(1).equals(accepted) ? Optional.of(next) : Optional.empty();
    } catch (JsonProcessingException e) {
      throw invalid();
    }
  }

  static boolean canPublish(Properties info, long rssLimit, long bytes) {
    if (info == null || rssLimit <= 0) return false;
    long max = Long.parseLong(info.getProperty("maxmemory", "-1"));
    long used = Long.parseLong(info.getProperty("used_memory", "-1"));
    long rss = Long.parseLong(info.getProperty("used_memory_rss", "-1"));
    if (max < 0 || used < 0 || rss < 0) return false;
    // RSS는 컨테이너 전체 사용량을 알 수 없을 때 쓰는 주 프로세스의 근삿값이다.
    long extra = bytes * 2;
    double pressure =
        Math.max(
            (used + extra) / (double) (max == 0 ? rssLimit : max),
            (rss + extra) / (double) rssLimit);
    if (pressure >= 0.70) log.warn("라벨 사전 교체 예상 메모리 비율={} 게시 허용={}", pressure, pressure < 0.85);
    return pressure < 0.85;
  }

  @Override
  public void invalidate() {
    // 집계 중이던 작업이 오래된 본문을 다시 게시하지 못하게 임대도 함께 지운다.
    redis.delete(List.of(DATA, LEASE));
  }

  private static DataRetrievalFailureException invalid() {
    return new DataRetrievalFailureException("라벨 검색 사전 검증 실패");
  }

  @Override
  public void destroy() {
    factory.destroy();
  }
}
