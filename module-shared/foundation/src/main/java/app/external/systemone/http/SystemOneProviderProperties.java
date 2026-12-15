package app.external.systemone.http;

import app.external.http.HttpProviderProperties;
import java.time.Duration;
import lombok.Getter;
import lombok.Setter;

/** System One 공급자 설정. 전송 설정에 결정 모델을 더한다. 공급자별 기본값은 하위 클래스가 생성자에서 정한다. */
@Getter
@Setter
public abstract class SystemOneProviderProperties extends HttpProviderProperties {
  private String model;

  protected SystemOneProviderProperties(
      String baseUrl, String model, Duration connectTimeout, Duration readTimeout) {
    super(baseUrl, connectTimeout, readTimeout);
    this.model = model;
  }
}
