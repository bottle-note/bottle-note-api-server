package app.bottlenote.vision.repository;

import app.bottlenote.global.redis.config.LettuceClientSupport;
import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.domain.LabelReadingCache;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** 판독 캐시와 분석 한도 조회에만 짧은 타임아웃을 쓴다. */
@Component
final class VisionRedisClient implements DisposableBean {
  private final LettuceConnectionFactory factory;
  final StringRedisTemplate template;

  VisionRedisClient(
      RedisConnectionFactory connectionFactory,
      @Value("${bottlenote.vision.redis-timeout:500ms}") Duration timeout) {
    factory = LettuceClientSupport.dedicatedFactory(connectionFactory, timeout);
    try {
      LettuceClientSupport.start(factory);
      template = new StringRedisTemplate(factory);
    } catch (RuntimeException e) {
      factory.destroy();
      throw e;
    }
  }

  @Bean
  LabelReadingCache streamLabelReadingCache(ObjectMapper mapper, VisionProperties properties) {
    return new RedisLabelReadingCache(template, mapper, properties);
  }

  @Override
  public void destroy() {
    factory.destroy();
  }
}
