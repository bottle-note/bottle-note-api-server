package app.bottlenote.vision.constant;

import app.external.imagereading.dto.response.ImageReadingFailureType;

/** 실패 사유 코드. 저장하는 값은 vision_analyses.failure_reason과 같다. */
public enum VisionFailureReason {
  UNSUPPORTED_FORMAT,
  FILE_TOO_LARGE,
  RESOLUTION_EXCEEDED,
  DECODE_FAILED,
  CONCURRENCY_LIMIT_EXCEEDED,
  CALL_LIMIT_EXCEEDED,
  READER_NOT_CONFIGURED,
  READER_UNAVAILABLE,
  READER_REJECTED,
  INVALID_LABEL_OUTPUT,
  CANDIDATE_LOOKUP_FAILED,
  PHOTO_STORAGE_FAILED,
  RECORD_FAILED;

  /** 판독 공급자의 실패를 다시 시도할 수 있는지에 따라 묶는다. */
  public static VisionFailureReason from(ImageReadingFailureType type) {
    return switch (type) {
      case NOT_CONFIGURED -> READER_NOT_CONFIGURED;
      case INVALID_RESPONSE, INCOMPLETE -> INVALID_LABEL_OUTPUT;
      default -> type.isRetryable() ? READER_UNAVAILABLE : READER_REJECTED;
    };
  }
}
