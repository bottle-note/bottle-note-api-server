package app.bottlenote.vision.service;

import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** 분석 요청 하나의 시간 제한과 전송 상태. 병렬 모델 호출도 같은 마감 시각을 사용한다. */
public final class VisionAnalysisSession {
  private static final long PICK_LIMIT = TimeUnit.SECONDS.toNanos(8);
  private static final long TIMEOUT = TimeUnit.SECONDS.toNanos(10);

  private final boolean streaming;
  private final VisionAnalysisObserver observer;
  private final LongSupplier elapsedNanos;
  private final Set<Thread> modelCalls = new HashSet<>();
  private volatile boolean expired;
  private volatile Boolean charged = false;

  public static VisionAnalysisSession stream(VisionAnalysisObserver observer) {
    long start = System.nanoTime();
    return new VisionAnalysisSession(observer, () -> System.nanoTime() - start);
  }

  static VisionAnalysisSession unlimited() {
    return new VisionAnalysisSession(VisionAnalysisObserver.NONE, () -> 0L, false);
  }

  VisionAnalysisSession(VisionAnalysisObserver observer, LongSupplier elapsedNanos) {
    this(observer, elapsedNanos, true);
  }

  boolean streaming() {
    return streaming;
  }

  private VisionAnalysisSession(
      VisionAnalysisObserver observer, LongSupplier elapsedNanos, boolean streaming) {
    this.streaming = streaming;
    this.observer = observer;
    this.elapsedNanos = elapsedNanos;
  }

  VisionAnalysisObserver observer() {
    return observer;
  }

  public long remainingNanos() {
    return expired ? 0 : Math.max(0, TIMEOUT - elapsedNanos.getAsLong());
  }

  void check() {
    if (remainingNanos() == 0) throw new VisionException(VisionExceptionCode.ANALYSIS_TIMEOUT);
  }

  boolean canStartPick() {
    check();
    return elapsedNanos.getAsLong() < PICK_LIMIT;
  }

  // 만료 시 모델 대기만 깨운다. 트랜잭션 정리와 예약 반납은 호출 스레드에서 마친다.
  public synchronized void expire() {
    if (expired) return;
    expired = true;
    modelCalls.forEach(Thread::interrupt);
  }

  <T> T callModel(Supplier<T> call) {
    Thread current = Thread.currentThread();
    synchronized (this) {
      check();
      modelCalls.add(current);
    }
    T result;
    try {
      result = call.get();
    } finally {
      synchronized (this) {
        modelCalls.remove(current);
        if (expired) Thread.interrupted();
      }
    }
    check();
    return result;
  }

  public Boolean charged() {
    return charged;
  }

  synchronized void charging() {
    check();
    charged = null;
  }

  synchronized void sending() {
    check();
    charged = true;
  }

  void settled(boolean charged) {
    this.charged = charged;
  }
}
