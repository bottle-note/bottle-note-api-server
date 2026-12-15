package app.external.http;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 외부 공급자 공통 HTTP 전송 계층. 제한 시간과 Bearer 인증을 적용해 JSON을 POST하고, 전송 오류를 {@link
 * HttpExchange.NotReceived}로 돌려준다. 상태 코드 해석과 본문 변환은 호출 측이 한다.
 */
public class HttpProviderTransport {

  private final RestClient restClient;
  private final String path;

  public HttpProviderTransport(RestClient restClient, String path) {
    this.restClient = restClient;
    this.path = path;
  }

  public static HttpProviderTransport create(
      RestClient.Builder builder, HttpProviderProperties properties, String path) {
    HttpClient httpClient =
        HttpClient.newBuilder().connectTimeout(properties.getConnectTimeout()).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(properties.getReadTimeout());

    RestClient restClient =
        builder
            .baseUrl(properties.getBaseUrl())
            .requestFactory(requestFactory)
            .defaultHeaders(
                headers -> {
                  if (properties.hasApiKey()) {
                    headers.setBearerAuth(properties.getApiKey());
                  }
                })
            .build();
    return new HttpProviderTransport(restClient, path);
  }

  /** 직렬화가 끝난 JSON 본문을 보낸다. 네트워크 I/O 전에 직렬화 오류를 걸러내기 위해 객체가 아니라 바이트를 받는다. */
  public HttpExchange post(byte[] jsonBody) {
    try {
      return restClient
          .post()
          .uri(path)
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON)
          .body(jsonBody)
          .exchange(
              (request, response) ->
                  new HttpExchange.Received(
                      response.getStatusCode().value(),
                      response.getHeaders(),
                      new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    } catch (ResourceAccessException e) {
      return new HttpExchange.NotReceived(HttpFailureKind.fromTransport(e), e.getMessage());
    } catch (RestClientException e) {
      return new HttpExchange.NotReceived(HttpFailureKind.TRANSPORT_ERROR, e.getMessage());
    }
  }
}
