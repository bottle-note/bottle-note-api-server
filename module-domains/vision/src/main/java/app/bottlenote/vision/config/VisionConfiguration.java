package app.bottlenote.vision.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(VisionProperties.class)
public class VisionConfiguration {
  public static final String PHOTO_GATE_EXECUTOR = "visionPhotoGateExecutor";

  /** 라벨 판독과 동시에 사진 판정을 부를 때 쓴다. 모델 응답을 기다리는 일이라 가상 스레드로 실행한다. */
  @Bean(name = PHOTO_GATE_EXECUTOR, destroyMethod = "close")
  public ExecutorService visionPhotoGateExecutor() {
    return Executors.newThreadPerTaskExecutor(
        Thread.ofVirtual().name("vision-photo-gate-", 0).factory());
  }
}
