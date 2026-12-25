package app.bottlenote.vision.exception;

import app.bottlenote.global.exception.custom.code.ExceptionCode;
import app.bottlenote.vision.constant.VisionFailureReason;
import org.springframework.http.HttpStatus;

public enum VisionExceptionCode implements ExceptionCode {
  ANALYSIS_ID_INVALID(HttpStatus.BAD_REQUEST, "분석 기록 번호를 확인해 주세요."),
  ANALYSIS_NOT_FOUND(HttpStatus.NOT_FOUND, "분석 기록을 찾을 수 없습니다."),
  REGISTRATION_NOT_FOUND(HttpStatus.NOT_FOUND, "등록 요청을 찾을 수 없습니다."),
  REGISTRATION_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "주류를 찾지 못한 분석에만 등록을 요청할 수 있습니다."),

  // 업로드 요청 자체의 오류
  PHOTO_REQUIRED(HttpStatus.BAD_REQUEST, "분석할 사진이 없거나 올바른 multipart 요청이 아닙니다."),
  PHOTO_SINGLE_REQUIRED(HttpStatus.BAD_REQUEST, "사진은 photo 필드에 한 장만 보내야 합니다."),

  // 전처리 거절
  PHOTO_UNSUPPORTED_FORMAT(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "JPEG와 HEIC·HEIF 사진만 분석할 수 있습니다."),
  PHOTO_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "사진은 4MB 이하여야 합니다."),
  PHOTO_RESOLUTION_EXCEEDED(HttpStatus.PAYLOAD_TOO_LARGE, "사진의 해상도가 허용 범위를 넘었습니다."),
  PHOTO_DECODE_FAILED(HttpStatus.UNPROCESSABLE_ENTITY, "사진을 읽을 수 없습니다."),

  // 한도 초과
  ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "동시에 실행할 수 있는 분석 건수를 넘었습니다."),
  ANALYSIS_CALL_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "관리자별 분석 호출 한도를 넘었습니다."),

  DAILY_ANALYSIS_LIMIT_EXCEEDED(
      HttpStatus.TOO_MANY_REQUESTS, "오늘 분석할 수 있는 10장을 모두 사용했어요. 내일 다시 시도해 주세요."),
  ANALYSIS_PENDING(HttpStatus.TOO_MANY_REQUESTS, "분석 중인 사진이 있어요. 결과를 확인한 뒤 다시 시도해 주세요."),
  ANALYSIS_QUOTA_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "사용 횟수를 확인할 수 없어요. 잠시 후 다시 확인해 주세요."),

  CANDIDATE_LOOKUP_UNAVAILABLE(
      HttpStatus.SERVICE_UNAVAILABLE, "주류 후보를 조회할 수 없어요. 잠시 후 다시 시도해 주세요."),
  ANALYSIS_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "사진 분석 시간이 초과됐어요. 남은 횟수를 확인해 주세요."),

  // 모델 호출 실패
  LABEL_READER_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "라벨 판독 모델이 설정되지 않았습니다."),
  LABEL_READER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "라벨 판독 모델을 일시적으로 호출할 수 없습니다."),
  LABEL_READER_REJECTED(HttpStatus.BAD_GATEWAY, "라벨 판독 모델이 요청을 거절했습니다."),
  LABEL_OUTPUT_INVALID(HttpStatus.BAD_GATEWAY, "라벨 판독 모델의 응답을 해석할 수 없습니다."),

  // 저장 실패
  PHOTO_STORAGE_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "분석 사진을 저장하지 못했습니다."),
  ANALYSIS_RECORD_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "분석 기록을 저장하지 못했습니다.");

  public static VisionExceptionCode from(VisionFailureReason reason) {
    return switch (reason) {
      case UNSUPPORTED_FORMAT -> PHOTO_UNSUPPORTED_FORMAT;
      case FILE_TOO_LARGE -> PHOTO_TOO_LARGE;
      case RESOLUTION_EXCEEDED -> PHOTO_RESOLUTION_EXCEEDED;
      case DECODE_FAILED -> PHOTO_DECODE_FAILED;
      case CONCURRENCY_LIMIT_EXCEEDED -> ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED;
      case CALL_LIMIT_EXCEEDED -> ANALYSIS_CALL_LIMIT_EXCEEDED;
      case READER_NOT_CONFIGURED -> LABEL_READER_NOT_CONFIGURED;
      case READER_UNAVAILABLE -> LABEL_READER_UNAVAILABLE;
      case READER_REJECTED -> LABEL_READER_REJECTED;
      case INVALID_LABEL_OUTPUT -> LABEL_OUTPUT_INVALID;
      case PHOTO_STORAGE_FAILED -> PHOTO_STORAGE_FAILED;
      case RECORD_FAILED -> ANALYSIS_RECORD_FAILED;
    };
  }

  private final HttpStatus httpStatus;
  private final String message;

  VisionExceptionCode(HttpStatus httpStatus, String message) {
    this.httpStatus = httpStatus;
    this.message = message;
  }

  @Override
  public String getMessage() {
    return message;
  }

  @Override
  public HttpStatus getHttpStatus() {
    return httpStatus;
  }
}
