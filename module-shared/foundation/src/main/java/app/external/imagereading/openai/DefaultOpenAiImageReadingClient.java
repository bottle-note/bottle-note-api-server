package app.external.imagereading.openai;

import app.external.http.ProviderErrorSummary;
import app.external.imagereading.ImageReadingClient;
import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.imagereading.dto.response.ImageReadingFailureType;
import app.external.imagereading.dto.response.ImageReadingResult;
import app.external.imagereading.dto.response.ImageReadingResult.Failure;
import app.external.imagereading.openai.config.OpenAiImageReadingProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * OpenAI Responses API 기반 이미지 판독 클라이언트. 계약 변환은 {@link OpenAiResponsesMapper}에 맡기고 전송 오류와 HTTP 상태를
 * 실패 유형으로 분류한다. 분류 기준은 System One 클라이언트와 같다.
 */
@Slf4j
public class DefaultOpenAiImageReadingClient implements ImageReadingClient {
  public static final String RESPONSES_PATH = "/v1/responses";
  static final String REQUEST_ID_HEADER = "x-request-id";

  private final RestClient restClient;
  private final OpenAiResponsesMapper mapper;
  private final OpenAiImageReadingProperties properties;
  private final ObjectMapper objectMapper;

  public DefaultOpenAiImageReadingClient(
      RestClient restClient,
      OpenAiResponsesMapper mapper,
      OpenAiImageReadingProperties properties,
      ObjectMapper objectMapper) {
    this.restClient = restClient;
    this.mapper = mapper;
    this.properties = properties;
    this.objectMapper = objectMapper;
  }

  /** 설정의 연결·응답 제한 시간과 인증 헤더를 적용한 클라이언트를 만든다. */
  public static DefaultOpenAiImageReadingClient create(
      RestClient.Builder builder,
      OpenAiImageReadingProperties properties,
      ObjectMapper objectMapper) {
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
    return new DefaultOpenAiImageReadingClient(
        restClient, new OpenAiResponsesMapper(objectMapper), properties, objectMapper);
  }

  @Override
  public ImageReadingResult read(ImageReadingRequest request) {
    if (!properties.hasApiKey()) {
      return Failure.of(ImageReadingFailureType.NOT_CONFIGURED, "OpenAI API Key가 설정되지 않았습니다");
    }
    long start = System.nanoTime();
    Called called = call(request);
    ImageReadingResult result = called.result();
    long elapsedMs = (System.nanoTime() - start) / 1_000_000;
    if (result instanceof Failure failure) {
      log.warn(
          "[ImageReading:OpenAI] 호출 실패 type={}, status={}, requestId={}, responseId={}, elapsedMs={}",
          failure.type(),
          failure.httpStatus(),
          called.requestId(),
          failure.responseId(),
          elapsedMs);
    } else if (result instanceof ImageReadingResult.Success success) {
      log.debug(
          "[ImageReading:OpenAI] 호출 성공 requestId={}, responseId={}, elapsedMs={}",
          called.requestId(),
          success.responseId(),
          elapsedMs);
    }
    return result;
  }

  private Called call(ImageReadingRequest request) {
    byte[] body;
    try {
      body = objectMapper.writeValueAsBytes(mapper.toRequest(request, properties));
    } catch (JsonProcessingException e) {
      // 예외 원문에 스키마나 이미지 일부가 섞일 수 있어 debug 로그로만 남긴다
      log.debug("[ImageReading:OpenAI] 요청 본문 직렬화 실패", e);
      return Called.of(
          Failure.of(ImageReadingFailureType.INVALID_REQUEST, "요청 본문을 JSON으로 직렬화할 수 없습니다"));
    }

    RawResponse response;
    try {
      response =
          restClient
              .post()
              .uri(RESPONSES_PATH)
              .contentType(MediaType.APPLICATION_JSON)
              .accept(MediaType.APPLICATION_JSON)
              .body(body)
              .exchange(
                  (req, res) ->
                      new RawResponse(
                          res.getStatusCode().value(),
                          res.getHeaders().getFirst(REQUEST_ID_HEADER),
                          new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    } catch (ResourceAccessException e) {
      return Called.of(
          Failure.of(
              isTimeout(e)
                  ? ImageReadingFailureType.TIMEOUT
                  : ImageReadingFailureType.TRANSPORT_ERROR,
              e.getMessage()));
    } catch (RestClientException e) {
      return Called.of(Failure.of(ImageReadingFailureType.TRANSPORT_ERROR, e.getMessage()));
    }

    if (response.status() < 200 || response.status() >= 300) {
      return new Called(httpFailure(response), response.requestId());
    }
    return new Called(mapper.toResult(response.body(), response.status()), response.requestId());
  }

  private boolean isTimeout(Throwable e) {
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
        return true;
      }
    }
    return false;
  }

  private Failure httpFailure(RawResponse response) {
    int status = response.status();
    ImageReadingFailureType type =
        switch (status) {
          case 400, 422 -> ImageReadingFailureType.INVALID_REQUEST;
          case 401, 403 -> ImageReadingFailureType.UNAUTHORIZED;
          case 429 -> ImageReadingFailureType.RATE_LIMITED;
          default ->
              status >= 500
                  ? ImageReadingFailureType.PROVIDER_UNAVAILABLE
                  : ImageReadingFailureType.INVALID_RESPONSE;
        };
    return new Failure(
        type, status, null, ProviderErrorSummary.of(status, response.body(), objectMapper));
  }

  private record RawResponse(int status, String requestId, String body) {}

  private record Called(ImageReadingResult result, String requestId) {
    static Called of(ImageReadingResult result) {
      return new Called(result, null);
    }
  }
}
