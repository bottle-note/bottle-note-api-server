package app.bottlenote.vision.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 라벨 분석 설정. 수치는 ADR에서 미결인 값이며 Admin 사용 결과로 정한다.
 *
 * @param limits 동시 실행과 관리자별 호출 한도
 * @param labelCache 판독 캐시
 * @param photoGate 사진 판정
 */
@ConfigurationProperties(prefix = "bottlenote.vision")
public record VisionProperties(
    @DefaultValue Limits limits,
    @DefaultValue LabelCache labelCache,
    @DefaultValue PhotoGate photoGate) {

  static final Duration MIN_ANALYSIS_LEASE = Duration.ofSeconds(1);

  /**
   * @param maxConcurrentAnalyses 모든 Pod를 합쳐 동시에 실행하는 분석 건수
   * @param analysisLease 분석 하나가 동시 실행 자리를 잡아 두는 최대 시간. Pod가 끝나지 못하고 사라져도 이 시간이 지나면 자리가 풀린다
   * @param analysesPerAdmin 관리자 한 명이 기간 안에 요청할 수 있는 분석 건수
   * @param adminWindow 관리자별 분석 건수를 세는 기간
   */
  public record Limits(
      @DefaultValue("2") int maxConcurrentAnalyses,
      @DefaultValue("2m") Duration analysisLease,
      @DefaultValue("100") int analysesPerAdmin,
      @DefaultValue("1d") Duration adminWindow) {

    public Limits {
      requirePositive(maxConcurrentAnalyses, "max-concurrent-analyses");
      requirePositive(analysesPerAdmin, "analyses-per-admin");
      // 임대 시간의 1/3마다 연장하므로 너무 짧으면 만료 전에 연장하지 못한다
      requireAtLeast(analysisLease, MIN_ANALYSIS_LEASE, "analysis-lease");
      requireAtLeast(adminWindow, Duration.ofMillis(1), "admin-window");
    }
  }

  /**
   * @param ttl 판독 결과를 보관하는 기간
   */
  public record LabelCache(@DefaultValue("7d") Duration ttl) {

    public LabelCache {
      requireAtLeast(ttl, Duration.ofMillis(1), "label-cache.ttl");
    }
  }

  /**
   * @param rejectThreshold 병 없음이나 판독 불가 판정을 받아들여 분석을 끝내는 최소 확률. 비어 있으면 판정을 기록만 하고 항상 라벨 판독으로 넘긴다
   */
  public record PhotoGate(Double rejectThreshold) {

    public PhotoGate {
      // NaN은 비교가 모두 거짓이므로 범위 안의 조건으로 검사한다
      if (rejectThreshold != null && !(rejectThreshold > 0 && rejectThreshold <= 1)) {
        throw new IllegalArgumentException("photo-gate.reject-threshold는 0 초과 1 이하여야 합니다");
      }
    }
  }

  private static void requirePositive(int value, String name) {
    if (value < 1) {
      throw new IllegalArgumentException(name + "는 1 이상이어야 합니다");
    }
  }

  // Redis 만료를 밀리초로 걸므로 밀리초로 바꾼 값으로 비교한다
  private static void requireAtLeast(Duration value, Duration minimum, String name) {
    if (value == null || value.toMillis() < minimum.toMillis()) {
      throw new IllegalArgumentException(name + "는 " + minimum.toMillis() + "ms 이상이어야 합니다");
    }
  }
}
