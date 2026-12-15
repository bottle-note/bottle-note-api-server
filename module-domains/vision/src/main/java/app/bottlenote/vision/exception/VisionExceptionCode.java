package app.bottlenote.vision.exception;

import app.bottlenote.global.exception.custom.code.ExceptionCode;
import org.springframework.http.HttpStatus;

public enum VisionExceptionCode implements ExceptionCode {
  ANALYSIS_NOT_FOUND(HttpStatus.NOT_FOUND, "분석 기록을 찾을 수 없습니다."),
  REGISTRATION_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "주류를 찾지 못한 분석에만 등록을 요청할 수 있습니다.");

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
