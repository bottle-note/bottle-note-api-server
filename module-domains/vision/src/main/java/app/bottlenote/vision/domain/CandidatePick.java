package app.bottlenote.vision.domain;

import java.util.Map;

/** 후보 고르기 결과. */
public sealed interface CandidatePick {

  ModelUsage usage();

  /** 고르기 요청과 응답. 테스트 대역처럼 기록하지 않으면 비어 있다. */
  LlmExchange exchange();

  /**
   * @param choice 고른 선택지. 후보를 골랐으면 그 주류 ID, 아니면 null
   * @param none 후보 중에 없다고 판단한 확률
   * @param ambiguous 사진만으로 후보를 가릴 수 없다고 판단한 확률
   * @param probabilities 주류 ID별 확률. 공급자가 주지 않은 후보는 빠질 수 있다
   */
  record Picked(
      Long choice,
      double none,
      double ambiguous,
      Map<Long, Double> probabilities,
      ModelUsage usage,
      LlmExchange exchange)
      implements CandidatePick {
    public Picked(
        Long choice,
        double none,
        double ambiguous,
        Map<Long, Double> probabilities,
        ModelUsage usage) {
      this(choice, none, ambiguous, probabilities, usage, null);
    }

    public Picked {
      probabilities = Map.copyOf(probabilities);
    }
  }

  /** 공급자 실패나 해석할 수 없는 응답. */
  record Unavailable(String cause, ModelUsage usage, LlmExchange exchange)
      implements CandidatePick {
    public Unavailable(String cause, ModelUsage usage) {
      this(cause, usage, null);
    }
  }
}
