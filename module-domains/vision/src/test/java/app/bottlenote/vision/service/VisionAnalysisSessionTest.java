package app.bottlenote.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import app.external.http.HttpProviderTransport;
import app.external.imagereading.openai.config.OpenAiImageReadingProperties;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

@Tag("unit")
@DisplayName("[unit] 분석 요청 시간 제한")
class VisionAnalysisSessionTest {
  @Test
  @DisplayName("한 요청이 만료되면 헤더와 본문을 기다리는 두 HTTP 호출을 중단하고 정리 작업에 인터럽트를 남기지 않는다")
  void 병렬_모델_호출을_중단한다() throws Exception {
    var arrived = new CountDownLatch(2);
    var release = new CountDownLatch(1);
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
      server.setExecutor(threads);
      server.createContext(
          "/",
          exchange -> {
            try (exchange) {
              exchange.getRequestBody().readAllBytes();
              if (exchange.getRequestURI().getPath().equals("/body")) {
                exchange.sendResponseHeaders(200, 2);
                exchange.getResponseBody().write('{');
                exchange.getResponseBody().flush();
              }
              arrived.countDown();
              release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          });
      server.start();
      try {
        var properties = new OpenAiImageReadingProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        var session = VisionAnalysisSession.stream(VisionAnalysisObserver.NONE);
        var header = threads.submit(() -> request(session, properties, "/headers"));
        var body = threads.submit(() -> request(session, properties, "/body"));

        assertThat(arrived.await(5, TimeUnit.SECONDS)).isTrue();
        session.expire();

        header.get(3, TimeUnit.SECONDS);
        body.get(3, TimeUnit.SECONDS);
        assertThat(session.remainingNanos()).isZero();
      } finally {
        release.countDown();
        server.stop(0);
      }
    }
  }

  private static void request(
      VisionAnalysisSession session, OpenAiImageReadingProperties properties, String path) {
    var transport = HttpProviderTransport.create(RestClient.builder(), properties, path);
    assertThatThrownBy(() -> session.callModel(() -> transport.post(new byte[0])))
        .isInstanceOfSatisfying(
            VisionException.class,
            e -> assertThat(e.getExceptionCode()).isEqualTo(VisionExceptionCode.ANALYSIS_TIMEOUT));
    assertThat(Thread.currentThread().isInterrupted()).isFalse();
  }
}
