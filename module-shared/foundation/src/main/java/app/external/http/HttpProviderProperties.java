package app.external.http;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;

/** 외부 HTTP 공급자 전송 설정. 공급자별 기본값과 설정 prefix는 하위 클래스가 정한다. */
@Getter
@Setter
public abstract class HttpProviderProperties {
  private String baseUrl;
  private String apiKey;
  private Duration connectTimeout;
  private Duration readTimeout;

  protected HttpProviderProperties(String baseUrl, Duration connectTimeout, Duration readTimeout) {
    this.baseUrl = baseUrl;
    this.connectTimeout = connectTimeout;
    this.readTimeout = readTimeout;
  }

  public boolean hasApiKey() {
    return apiKey != null && !apiKey.isBlank();
  }
}
