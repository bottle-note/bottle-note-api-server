package app.bottlenote.vision.constant;

/** 관리자가 분석 결과에 남기는 정답 상태. */
public enum VerificationStatus {
  /** 정답 주류를 지정했다. */
  ALCOHOL,
  /** 사진의 술이 보틀노트에 등록돼 있지 않다. */
  NOT_LISTED,
  /** 술병 아님, 여러 병, 흐림 등 분석하기에 맞지 않는 사진이다. 정답률 계산에서 뺀다. */
  UNUSABLE
}
