package app.external.http;

import org.springframework.http.HttpHeaders;

/** 공급자 HTTP 호출 한 번의 결과. 응답을 받았는지 여부만 나누고 본문 해석은 하지 않는다. */
public sealed interface HttpExchange {

  /** 응답을 받았다. 상태 코드는 성공이 아닐 수 있다. */
  record Received(int status, HttpHeaders headers, String body) implements HttpExchange {
    public boolean isSuccessful() {
      return status >= 200 && status < 300;
    }

    public String header(String name) {
      return name == null || headers == null ? null : headers.getFirst(name);
    }

    public HttpFailureKind failureKind() {
      return HttpFailureKind.fromStatus(status);
    }
  }

  /**
   * 응답을 받지 못했다.
   *
   * @param message 전송 계층 오류 설명. 응답 본문은 담지 않는다
   */
  record NotReceived(HttpFailureKind kind, String message) implements HttpExchange {}
}
