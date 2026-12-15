package app.external.http;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;

/** 공급자 호출 실패의 공통 분류. 공급자별 결과 타입은 이 분류를 자기 실패 유형으로 옮긴다. */
public enum HttpFailureKind {
  INVALID_REQUEST,
  UNAUTHORIZED,
  RATE_LIMITED,
  PROVIDER_UNAVAILABLE,
  INVALID_RESPONSE,
  TIMEOUT,
  TRANSPORT_ERROR;

  /** 성공이 아닌 HTTP 상태를 분류한다. */
  public static HttpFailureKind fromStatus(int status) {
    return switch (status) {
      case 400, 422 -> INVALID_REQUEST;
      case 401, 403 -> UNAUTHORIZED;
      case 429 -> RATE_LIMITED;
      default -> status >= 500 ? PROVIDER_UNAVAILABLE : INVALID_RESPONSE;
    };
  }

  /** 응답을 받지 못한 전송 오류를 제한 시간 초과와 그 밖의 오류로 나눈다. */
  public static HttpFailureKind fromTransport(Throwable error) {
    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
      if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
        return TIMEOUT;
      }
    }
    return TRANSPORT_ERROR;
  }
}
