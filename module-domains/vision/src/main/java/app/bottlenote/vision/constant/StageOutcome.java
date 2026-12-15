package app.bottlenote.vision.constant;

/** 단계 하나의 처리 결과. 실행하지 않은 단계는 기록하지 않는다. */
public enum StageOutcome {
  COMPLETED,
  FAILED,
  /** 판독 캐시에 결과가 있었다. 사진 판정과 라벨 판독을 건너뛴다. */
  HIT,
  /** 판독 캐시에 결과가 없었다. */
  MISS,
  /** 사진 판정 결과로 라벨 판독 없이 분석을 끝냈다. */
  STOPPED
}
