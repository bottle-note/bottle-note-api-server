package app.bottlenote.vision.constant;

/** 분석 단계. 실패 결과는 이 중 하나를 실패 단계로 담는다. */
public enum VisionStage {
  ADMISSION,
  PREPROCESS,
  LABEL_CACHE,
  PHOTO_GATE,
  LABEL_READING,
  EVIDENCE,
  CANDIDATE_LOOKUP,
  SCORING,
  CANDIDATE_PICK,
  RECORD
}
