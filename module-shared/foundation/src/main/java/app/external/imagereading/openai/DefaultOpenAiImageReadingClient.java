package app.external.imagereading.openai;

import app.external.http.HttpExchange;
import app.external.http.HttpProviderTransport;
import app.external.http.ProviderErrorSummary;
import app.external.imagereading.ImageReadingClient;
import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.imagereading.dto.response.ImageReadingFailureType;
import app.external.imagereading.dto.response.ImageReadingResult;
import app.external.imagereading.dto.response.ImageReadingResult.Failure;
import app.external.imagereading.openai.config.OpenAiImageReadingProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.RestClient;

/**
 * OpenAI Responses API 기반 이미지 판독 클라이언트. 전송과 실패 분류는 {@link HttpProviderTransport}를 결정 모델 클라이언트와 함께
 * 쓰고, 계약 변환은 {@link OpenAiResponsesMapper}에 맡긴다.
 *
 * <p>오류 응답 원문은 인증 키 일부나 요청의 data URL을 되돌려줄 수 있어 로그와 실패 결과에 남기지 않는다.
 */
@Slf4j
public class DefaultOpenAiImageReadingClient implements ImageReadingClient {
  public static final String RESPONSES_PATH = "/v1/responses";
  static final String REQUEST_ID_HEADER = "x-request-id";

  private final HttpProviderTransport transport;
  private final OpenAiResponsesMapper mapper;
  private final OpenAiImageReadingProperties properties;
  private final ObjectMapper objectMapper;

  public DefaultOpenAiImageReadingClient(
      HttpProviderTransport transport,
      OpenAiResponsesMapper mapper,
      OpenAiImageReadingProperties properties,
      ObjectMapper objectMapper) {
    this.transport = transport;
    this.mapper = mapper;
    this.properties = properties;
    this.objectMapper = objectMapper;
  }

  /** 설정의 연결·응답 제한 시간과 인증 헤더를 적용한 클라이언트를 만든다. */
  public static DefaultOpenAiImageReadingClient create(
      RestClient.Builder builder,
      OpenAiImageReadingProperties properties,
      ObjectMapper objectMapper) {
    return new DefaultOpenAiImageReadingClient(
        HttpProviderTransport.create(builder, properties, RESPONSES_PATH),
        new OpenAiResponsesMapper(objectMapper),
        properties,
        objectMapper);
  }

  @Override
  public String modelIdentifier() {
    return "openai:" + properties.getModel();
  }

  @Override
  public ImageReadingResult read(ImageReadingRequest request, Runnable beforeSend) {
    if (!properties.hasApiKey()) {
      return Failure.of(ImageReadingFailureType.NOT_CONFIGURED, "OpenAI API Key가 설정되지 않았습니다");
    }
    long start = System.nanoTime();
    Called called = call(request, beforeSend);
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

  private Called call(ImageReadingRequest request, Runnable beforeSend) {
    byte[] body;
    try {
      body = objectMapper.writeValueAsBytes(mapper.toRequest(request, properties));
    } catch (JsonProcessingException e) {
      // 예외 원문에 스키마나 이미지 일부가 섞일 수 있어 debug 로그로만 남긴다
      log.debug("[ImageReading:OpenAI] 요청 본문 직렬화 실패", e);
      return Called.of(
          Failure.of(ImageReadingFailureType.INVALID_REQUEST, "요청 본문을 JSON으로 직렬화할 수 없습니다"));
    }

    beforeSend.run();
    HttpExchange exchange = transport.post(body);
    if (exchange instanceof HttpExchange.NotReceived notReceived) {
      return Called.of(
          Failure.of(ImageReadingFailureType.from(notReceived.kind()), notReceived.message()));
    }
    HttpExchange.Received response = (HttpExchange.Received) exchange;
    String requestId = response.header(REQUEST_ID_HEADER);
    if (!response.isSuccessful()) {
      return new Called(httpFailure(response), requestId);
    }
    return new Called(mapper.toResult(response.body(), response.status()), requestId);
  }

  private Failure httpFailure(HttpExchange.Received response) {
    int status = response.status();
    return new Failure(
        ImageReadingFailureType.from(response.failureKind()),
        status,
        null,
        ProviderErrorSummary.of(status, response.body(), objectMapper));
  }

  private record Called(ImageReadingResult result, String requestId) {
    static Called of(ImageReadingResult result) {
      return new Called(result, null);
    }
  }
}
