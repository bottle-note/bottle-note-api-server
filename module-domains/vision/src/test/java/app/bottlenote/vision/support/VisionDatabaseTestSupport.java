package app.bottlenote.vision.support;

import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.repository.JpaVisionAnalysisRepository;
import java.nio.file.Path;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * 서브모듈의 V33 마이그레이션으로 스키마를 만든 MySQL에서 vision 엔티티만 올린다. Hibernate는 스키마를 validate만 한다.
 *
 * <p>vision은 실행 앱이 아니어서 Flyway 원본을 패키징하지 않으므로 마이그레이션 파일을 컨테이너 초기화 스크립트로 넣는다.
 */
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = VisionDatabaseTestSupport.JpaTestApplication.class)
public abstract class VisionDatabaseTestSupport {
  // 컨테이너 초기화는 파일 이름 순으로 실행되므로 버전 순서와 같다
  private static final String MIGRATION = "V33__add_vision_analysis.sql";
  private static final String LLM_CALLS_MIGRATION = "V34__add_vision_llm_calls.sql";
  private static final String VERIFICATION_MIGRATION = "V35__add_vision_verification.sql";

  // 테스트 클래스마다 멈추면 캐시된 컨텍스트가 옛 포트를 가리키므로 JVM에서 한 번만 띄운다
  @ServiceConnection
  protected static final MySQLContainer<?> MYSQL =
      new MySQLContainer<>(DockerImageName.parse("mysql:8.0.32"))
          .withDatabaseName("bottlenote")
          // 잠금 대기를 information_schema에서 확인하려면 PROCESS 권한이 필요하다
          .withUsername("root")
          .withPassword("root")
          .withCopyFileToContainer(
              MountableFile.forHostPath(
                  Path.of(System.getProperty("vision.migration.dir"), MIGRATION)),
              "/docker-entrypoint-initdb.d/" + MIGRATION)
          .withCopyFileToContainer(
              MountableFile.forHostPath(
                  Path.of(System.getProperty("vision.migration.dir"), LLM_CALLS_MIGRATION)),
              "/docker-entrypoint-initdb.d/" + LLM_CALLS_MIGRATION)
          .withCopyFileToContainer(
              MountableFile.forHostPath(
                  Path.of(System.getProperty("vision.migration.dir"), VERIFICATION_MIGRATION)),
              "/docker-entrypoint-initdb.d/" + VERIFICATION_MIGRATION);

  static {
    MYSQL.start();
  }

  @SpringBootConfiguration
  @EnableAutoConfiguration
  @EntityScan(basePackageClasses = VisionAnalysis.class)
  @EnableJpaRepositories(basePackageClasses = JpaVisionAnalysisRepository.class)
  @EnableJpaAuditing
  static class JpaTestApplication {}
}
