package app.external.imagereading.dto.response;

import app.external.http.HttpFailureKind;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ImageReadingFailureType {
  NOT_CONFIGURED("API Key 등 공급자 설정이 없음", false),
  INVALID_REQUEST("요청을 만들 수 없거나 공급자가 거부함 (400, 422)", false),
  UNAUTHORIZED("인증 실패 (401, 403)", false),
  RATE_LIMITED("요청 한도 초과 (429)", true),
  PROVIDER_UNAVAILABLE("공급자 서버 오류 또는 과부하 (5xx)", true),
  TIMEOUT("연결 또는 응답 시간 초과", true),
  TRANSPORT_ERROR("연결 실패 등 전송 오류", true),
  INVALID_RESPONSE("응답을 해석할 수 없거나 출력이 JSON이 아님", false),
  INCOMPLETE("출력 토큰 한도 등으로 응답이 완료되지 않음", false),
  REFUSED("모델이 판독을 거부함", false);

  private final String description;
  private final boolean retryable;

  /** 공통 전송 실패 분류를 이미지 판독 실패 유형으로 옮긴다. */
  public static ImageReadingFailureType from(HttpFailureKind kind) {
    return switch (kind) {
      case INVALID_REQUEST -> INVALID_REQUEST;
      case UNAUTHORIZED -> UNAUTHORIZED;
      case RATE_LIMITED -> RATE_LIMITED;
      case PROVIDER_UNAVAILABLE -> PROVIDER_UNAVAILABLE;
      case INVALID_RESPONSE -> INVALID_RESPONSE;
      case TIMEOUT -> TIMEOUT;
      case TRANSPORT_ERROR -> TRANSPORT_ERROR;
    };
  }
}
