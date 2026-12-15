package app.external.systemone.http;

import app.external.http.HttpExchange;
import app.external.http.HttpProviderTransport;
import app.external.http.ProviderErrorSummary;
import app.external.systemone.SystemOneClient;
import app.external.systemone.dto.request.SystemOneRequest;
import app.external.systemone.dto.response.SystemOneFailureType;
import app.external.systemone.dto.response.SystemOneResult;
import app.external.systemone.dto.response.SystemOneResult.Failure;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;

/**
 * HTTP 공급자 공통 골격. 설정 검증, 전송 오류와 HTTP 상태의 실패 분류, 로깅을 담당하고 계약 변환은 공급자 구현체에 맡긴다.
 *
 * <p>공급자 오류는 모두 {@link Failure}로 돌려준다. 호출 측 입력 오류(직렬화 불가 state 등)도 예외 대신 {@code INVALID_REQUEST}로
 * 돌려준다.
 */
@Slf4j
public abstract class AbstractHttpSystemOneClient implements SystemOneClient {
  static final String SERIALIZATION_FAILURE_MESSAGE = "요청 본문을 JSON으로 직렬화할 수 없습니다";

  private final String providerName;
  private final HttpProviderTransport transport;
  private final SystemOneProviderProperties properties;
  private final ObjectMapper objectMapper;

  protected AbstractHttpSystemOneClient(
      String providerName,
      HttpProviderTransport transport,
      SystemOneProviderProperties properties,
      ObjectMapper objectMapper) {
    this.providerName = providerName;
    this.transport = transport;
    this.properties = properties;
    this.objectMapper = objectMapper;
  }

  @Override
  public final SystemOneResult evaluate(SystemOneRequest request) {
    if (!properties.hasApiKey()) {
      return Failure.of(SystemOneFailureType.NOT_CONFIGURED, providerName + " API Key가 설정되지 않았습니다");
    }
    Optional<Failure> rejected = validateConfiguration();
    if (rejected.isPresent()) {
      return rejected.get();
    }

    long start = System.nanoTime();
    Called called = call(request);
    long elapsedMs = (System.nanoTime() - start) / 1_000_000;
    if (called.result() instanceof Failure failure) {
      log.warn(
          "[SystemOne:{}] 호출 실패 type={}, status={}, requestId={}, elapsedMs={}",
          providerName,
          failure.type(),
          failure.httpStatus(),
          called.requestId(),
          elapsedMs);
    } else {
      log.debug(
          "[SystemOne:{}] 호출 성공 requestId={}, elapsedMs={}",
          providerName,
          called.requestId(),
          elapsedMs);
    }
    return called.result();
  }

  protected SystemOneProviderProperties properties() {
    return properties;
  }

  /** 요청을 보내기 전 설정 상태를 검증한다. 거부할 이유가 없으면 비어 있다. */
  protected Optional<Failure> validateConfiguration() {
    return Optional.empty();
  }

  /** 공급자 응답에서 요청 ID를 읽을 헤더 이름. 없으면 null. */
  protected abstract String requestIdHeader();

  /**
   * @throws SystemOneContractException 요청을 공급자 형식으로 바꿀 수 없을 때
   */
  protected abstract Object toProviderRequest(SystemOneRequest request);

  /**
   * @throws SystemOneContractException 응답이 공급자 계약과 다를 때
   */
  protected abstract SystemOneResult.Success toResult(String body, SystemOneRequest request);

  private Called call(SystemOneRequest request) {
    byte[] body;
    try {
      body = objectMapper.writeValueAsBytes(toProviderRequest(request));
    } catch (SystemOneContractException e) {
      // 예외 원문에 state 값이 섞일 수 있어 Failure 메시지에는 담지 않고 debug 로그로만 남긴다
      log.debug("[SystemOne:{}] 요청 변환 실패", providerName, e);
      return Called.of(Failure.of(e.getType(), e.getMessage()));
    } catch (JsonProcessingException e) {
      log.debug("[SystemOne:{}] 요청 본문 직렬화 실패", providerName, e);
      return Called.of(
          Failure.of(SystemOneFailureType.INVALID_REQUEST, SERIALIZATION_FAILURE_MESSAGE));
    }

    HttpExchange exchange = transport.post(body);
    if (exchange instanceof HttpExchange.NotReceived notReceived) {
      return Called.of(
          Failure.of(SystemOneFailureType.from(notReceived.kind()), notReceived.message()));
    }
    HttpExchange.Received response = (HttpExchange.Received) exchange;

    String requestId = response.header(requestIdHeader());
    if (!response.isSuccessful()) {
      return new Called(httpFailure(response), requestId);
    }
    try {
      return new Called(toResult(response.body(), request), requestId);
    } catch (SystemOneContractException e) {
      return new Called(new Failure(e.getType(), response.status(), e.getMessage()), requestId);
    }
  }

  private Failure httpFailure(HttpExchange.Received response) {
    int status = response.status();
    return new Failure(
        SystemOneFailureType.from(response.failureKind()),
        status,
        ProviderErrorSummary.of(status, response.body(), objectMapper));
  }

  private record Called(SystemOneResult result, String requestId) {
    static Called of(SystemOneResult result) {
      return new Called(result, null);
    }
  }
}
