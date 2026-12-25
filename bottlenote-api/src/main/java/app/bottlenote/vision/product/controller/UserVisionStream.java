package app.bottlenote.vision.product.controller;

import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.product.dto.response.UserVisionStreamResponse;
import app.bottlenote.vision.service.UserVisionService;
import app.bottlenote.vision.service.VisionAnalysisObserver;
import app.bottlenote.vision.service.VisionAnalysisSession;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Slf4j
@Component
public class UserVisionStream {
  private final UserVisionService service;
  private final AsyncTaskExecutor executor;

  public UserVisionStream(
      UserVisionService service, @Qualifier("applicationTaskExecutor") AsyncTaskExecutor executor) {
    this.service = service;
    this.executor = executor;
  }

  public SseEmitter open(long userId, byte[] photo) {
    var stream = new Stream();
    executor.execute(
        () -> {
          try {
            analyze(stream, userId, photo);
          } finally {
            stream.done.countDown();
          }
        });
    Thread.ofVirtual().name("vision-deadline").start(stream::watch);
    return stream.emitter;
  }

  private void analyze(Stream stream, long userId, byte[] photo) {
    if (stream.closed) return;
    try {
      var analysis = service.analyze(userId, photo, stream.session);
      if (analysis.result() instanceof VisionAnalysisResult.Failed failure) {
        stream.finish(
            "error",
            UserVisionErrors.response(
                    VisionExceptionCode.from(failure.reason()), analysis.charged())
                .getBody());
      } else {
        stream.finish(
            "completed",
            UserVisionStreamResponse.from(analysis.result(), analysis.quota(), stream.scores));
      }
    } catch (VisionException failure) {
      var code = (VisionExceptionCode) failure.getExceptionCode();
      Boolean charged =
          code == VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE ? null : stream.session.charged();
      stream.finish("error", UserVisionErrors.response(code, charged).getBody());
    } catch (RuntimeException failure) {
      log.error("[Vision] 스트림 분석 실패 cause={}", failure.getClass().getName());
      stream.finish("error", UserVisionErrors.unknown().getBody());
    }
  }

  private static final class Stream implements VisionAnalysisObserver {
    private Map<Long, Double> scores = Map.of();
    private final VisionAnalysisSession session = VisionAnalysisSession.stream(this);
    // 컨테이너가 응답을 닫기 전에 10초 오류 이벤트를 전송할 여유를 둔다.
    private final SseEmitter emitter = new SseEmitter(Duration.ofSeconds(12).toMillis());
    private final CountDownLatch done = new CountDownLatch(1);
    private volatile boolean closed;

    Stream() {
      emitter.onCompletion(() -> closed = true);
      emitter.onError(error -> closed = true);
      emitter.onTimeout(this::timeout);
    }

    private void watch() {
      try {
        long untilHeartbeat = session.remainingNanos() - TimeUnit.SECONDS.toNanos(5);
        if (done.await(untilHeartbeat, TimeUnit.NANOSECONDS)) return;
        if (session.remainingNanos() > 0) send(SseEmitter.event().comment("keep-alive"));
        if (!done.await(session.remainingNanos(), TimeUnit.NANOSECONDS)) timeout();
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      }
    }

    private void timeout() {
      session.expire();
      terminate(
          "error",
          UserVisionErrors.response(VisionExceptionCode.ANALYSIS_TIMEOUT, session.charged())
              .getBody());
    }

    @Override
    public void onCandidatesRanked(Map<Long, Double> scores) {
      if (scores.values().stream().allMatch(score -> score >= 0 && score <= 1)) {
        this.scores = scores;
      }
    }

    @Override
    public void onStageStarted(VisionStage stage) {
      // 각 구간의 첫 단계만 보낸다. 캐시 적중과 조기 종료는 건너뛴 단계를 보내지 않는다.
      String phase =
          switch (stage) {
            case PREPROCESS -> "CHECKING_PHOTO";
            case LABEL_READING -> "READING_LABEL";
            case EVIDENCE -> "MATCHING";
            case RECORD -> "FINALIZING";
            default -> null;
          };
      if (phase != null) {
        send(
            SseEmitter.event()
                .name("progress")
                .data(Map.of("stage", phase), MediaType.APPLICATION_JSON));
      }
    }

    synchronized void finish(String name, Object data) {
      if (closed) return;
      if (session.remainingNanos() == 0) {
        timeout();
        return;
      }
      terminate(name, data);
    }

    private synchronized void terminate(String name, Object data) {
      if (closed) return;
      send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
      if (!closed) {
        closed = true;
        emitter.complete();
      }
    }

    private synchronized void send(SseEmitter.SseEventBuilder event) {
      if (closed) return;
      try {
        emitter.send(event);
      } catch (IOException | IllegalStateException failure) {
        // 클라이언트가 먼저 떠나도 분석 기한과 예약 정리는 그대로 지킨다.
        closed = true;
        log.debug("[Vision] 스트림 전송 종료 cause={}", failure.getClass().getName());
      }
    }
  }
}
