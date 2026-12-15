package app.external.imagereading.openai;

import static org.assertj.core.api.Assertions.assertThat;

import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.imagereading.dto.response.ImageReadingFailureType;
import app.external.imagereading.dto.response.ImageReadingResult;
import app.external.imagereading.dto.response.ImageReadingResult.Failure;
import app.external.imagereading.dto.response.ImageReadingResult.Success;
import app.external.imagereading.openai.config.OpenAiImageReadingProperties;
import app.external.media.InputImage;
import app.external.systemone.StubProviderServer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.client.RestClient;

/** 로컬 HTTP 서버로 OpenAI Responses 계약을 재현해 실제 RestClient 전송 경로까지 검증한다. */
@Tag("unit")
@DisplayName("DefaultOpenAiImageReadingClient 단위 테스트")
class DefaultOpenAiImageReadingClientTest {
  private static final String API_KEY = "test-openai-key";
  private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x10, 0x20};
  private static final Map<String, Object> SCHEMA =
      Map.of(
          "type",
          "object",
          "properties",
          Map.of("name", Map.of("type", "string")),
          "required",
          List.of("name"),
          "additionalProperties",
          false);

  private final ObjectMapper objectMapper = new ObjectMapper();
  private StubProviderServer server;

  @BeforeEach
  void setUp() throws IOException {
    server = new StubProviderServer(DefaultOpenAiImageReadingClient.RESPONSES_PATH);
  }

  @AfterEach
  void tearDown() {
    server.close();
  }

  @Nested
  @DisplayName("성공 응답")
  class SuccessCase {

    @Test
    @DisplayName("이미지와 지시문을 사용자 메시지로, 스키마를 strict json_schema로 보내고 출력 JSON 원문을 돌려준다")
    void read_이미지를_구조화된_JSON으로_판독할_수_있다() throws IOException {
      server.respond(200, completedBody("{\"name\":\"Glenfiddich 12\"}"));
      OpenAiImageReadingProperties properties = properties();
      properties.setReasoningEffort("low");

      ImageReadingResult result = client(properties).read(request());

      assertThat(result).isInstanceOf(Success.class);
      Success success = (Success) result;
      assertThat(success.responseId()).isEqualTo("resp_123");
      assertThat(success.model()).isEqualTo("gpt-6-luna-2026-10-01");
      assertThat(success.outputJson()).isEqualTo("{\"name\":\"Glenfiddich 12\"}");
      assertThat(success.usage().inputTokens()).isEqualTo(812);
      assertThat(success.usage().outputTokens()).isEqualTo(40);
      assertThat(success.usage().totalTokens()).isEqualTo(852);

      assertThat(server.lastAuthorization()).isEqualTo("Bearer " + API_KEY);
      JsonNode sent = objectMapper.readTree(server.lastRequestBody());
      assertThat(sent.path("model").asText()).isEqualTo("gpt-6-luna");
      assertThat(sent.path("store").asBoolean(true)).isFalse();
      assertThat(sent.path("max_output_tokens").asInt()).isEqualTo(700);
      assertThat(sent.at("/reasoning/effort").asText()).isEqualTo("low");
      assertThat(sent.at("/input/0/role").asText()).isEqualTo("user");
      assertThat(sent.at("/input/0/content/0/type").asText()).isEqualTo("input_text");
      assertThat(sent.at("/input/0/content/0/text").asText()).isEqualTo("라벨을 읽어라");
      assertThat(sent.at("/input/0/content/1/type").asText()).isEqualTo("input_image");
      assertThat(sent.at("/input/0/content/1/image_url").asText())
          .isEqualTo("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(JPEG));
      assertThat(sent.at("/text/format/type").asText()).isEqualTo("json_schema");
      assertThat(sent.at("/text/format/name").asText()).isEqualTo("bottle_label");
      assertThat(sent.at("/text/format/strict").asBoolean()).isTrue();
      assertThat(sent.at("/text/format/schema/required/0").asText()).isEqualTo("name");
    }

    @Test
    @DisplayName("reasoning effort를 설정하지 않으면 reasoning 필드를 보내지 않는다")
    void read_reasoning_설정이_없으면_생략할_수_있다() throws IOException {
      server.respond(200, completedBody("{\"name\":\"x\"}"));

      client(properties()).read(request());

      assertThat(objectMapper.readTree(server.lastRequestBody()).has("reasoning")).isFalse();
    }
  }

  @Nested
  @DisplayName("실패 응답")
  class FailureCase {

    @Test
    @DisplayName("API Key가 없으면 요청을 보내지 않고 NOT_CONFIGURED 실패를 반환한다")
    void read_API_Key_미설정을_처리할_수_있다() {
      OpenAiImageReadingProperties properties = properties();
      properties.setApiKey(" ");

      Failure failure = failure(client(properties).read(request()));

      assertThat(failure.type()).isEqualTo(ImageReadingFailureType.NOT_CONFIGURED);
      assertThat(server.requestCount()).isZero();
    }

    @ParameterizedTest(name = "HTTP {0} -> {1}")
    @CsvSource({
      "400, INVALID_REQUEST",
      "401, UNAUTHORIZED",
      "403, UNAUTHORIZED",
      "429, RATE_LIMITED",
      "500, PROVIDER_UNAVAILABLE",
      "503, PROVIDER_UNAVAILABLE",
      "404, INVALID_RESPONSE"
    })
    @DisplayName("비정상 HTTP 상태를 실패 유형으로 변환하고 OpenAI 오류 본문의 메시지를 담는다")
    void read_비정상_상태를_실패로_변환할_수_있다(int status, ImageReadingFailureType expected) {
      server.respond(status, "{\"error\":{\"message\":\"provider said no\"}}");

      Failure failure = failure(client(properties()).read(request()));

      assertThat(failure.type()).isEqualTo(expected);
      assertThat(failure.httpStatus()).isEqualTo(status);
      assertThat(failure.message()).isEqualTo("provider said no");
    }

    @Test
    @DisplayName("응답이 readTimeout보다 늦으면 TIMEOUT 실패를 반환한다")
    void read_응답_지연을_타임아웃으로_처리할_수_있다() {
      server.respondAfter(Duration.ofMillis(1500), 200, completedBody("{\"name\":\"x\"}"));
      OpenAiImageReadingProperties properties = properties();
      properties.setReadTimeout(Duration.ofMillis(200));

      Failure failure = failure(client(properties).read(request()));

      assertThat(failure.type()).isEqualTo(ImageReadingFailureType.TIMEOUT);
      assertThat(failure.retryable()).isTrue();
    }

    @Test
    @DisplayName("서버에 연결할 수 없으면 TRANSPORT_ERROR 실패를 반환한다")
    void read_연결_실패를_전송_오류로_처리할_수_있다() throws IOException {
      OpenAiImageReadingProperties properties = properties();
      properties.setBaseUrl(StubProviderServer.unusedBaseUrl());

      Failure failure = failure(client(properties).read(request()));

      assertThat(failure.type()).isEqualTo(ImageReadingFailureType.TRANSPORT_ERROR);
      assertThat(failure.httpStatus()).isNull();
    }

    @Test
    @DisplayName("모델이 refusal을 돌려주면 응답 ID를 담은 REFUSED 실패를 반환한다")
    void read_거부_응답을_처리할_수_있다() {
      server.respond(
          200,
          """
          {"id":"resp_9","model":"gpt-6-luna","status":"completed",
           "output":[{"type":"message","content":[{"type":"refusal","refusal":"no"}]}]}
          """);

      Failure failure = failure(client(properties()).read(request()));

      assertThat(failure.type()).isEqualTo(ImageReadingFailureType.REFUSED);
      assertThat(failure.responseId()).isEqualTo("resp_9");
    }

    @Test
    @DisplayName("status가 incomplete면 사유를 담은 INCOMPLETE 실패를 반환한다")
    void read_미완료_응답을_처리할_수_있다() {
      server.respond(
          200,
          """
          {"id":"resp_8","model":"gpt-6-luna","status":"incomplete",
           "incomplete_details":{"reason":"max_output_tokens"},
           "output":[{"type":"message","content":[{"type":"output_text","text":"{\\"na"}]}]}
          """);

      Failure failure = failure(client(properties()).read(request()));

      assertThat(failure.type()).isEqualTo(ImageReadingFailureType.INCOMPLETE);
      assertThat(failure.message()).contains("max_output_tokens");
    }

    @Test
    @DisplayName("output_text가 JSON 객체가 아니면 INVALID_RESPONSE 실패를 반환한다")
    void read_JSON이_아닌_출력을_처리할_수_있다() {
      server.respond(200, completedBody("not json"));

      Failure failure = failure(client(properties()).read(request()));

      assertThat(failure.type()).isEqualTo(ImageReadingFailureType.INVALID_RESPONSE);
    }

    @Test
    @DisplayName("message 항목이 없으면 INVALID_RESPONSE 실패를 반환한다")
    void read_출력이_없는_응답을_처리할_수_있다() {
      server.respond(
          200,
          """
          {"id":"resp_7","model":"gpt-6-luna","status":"completed",
           "output":[{"type":"reasoning","summary":[]}]}
          """);

      Failure failure = failure(client(properties()).read(request()));

      assertThat(failure.type()).isEqualTo(ImageReadingFailureType.INVALID_RESPONSE);
    }

    @Test
    @DisplayName("200이지만 본문이 JSON이 아니면 INVALID_RESPONSE 실패를 반환한다")
    void read_해석_불가_응답을_처리할_수_있다() {
      server.respond(200, "not-json");

      Failure failure = failure(client(properties()).read(request()));

      assertThat(failure.type()).isEqualTo(ImageReadingFailureType.INVALID_RESPONSE);
    }
  }

  private DefaultOpenAiImageReadingClient client(OpenAiImageReadingProperties properties) {
    return DefaultOpenAiImageReadingClient.create(RestClient.builder(), properties, objectMapper);
  }

  private OpenAiImageReadingProperties properties() {
    OpenAiImageReadingProperties properties = new OpenAiImageReadingProperties();
    properties.setBaseUrl(server.baseUrl());
    properties.setApiKey(API_KEY);
    properties.setConnectTimeout(Duration.ofSeconds(1));
    properties.setReadTimeout(Duration.ofSeconds(2));
    return properties;
  }

  private static ImageReadingRequest request() {
    return new ImageReadingRequest("라벨을 읽어라", InputImage.jpeg(JPEG), "bottle_label", SCHEMA);
  }

  private String completedBody(String outputText) {
    try {
      String text = objectMapper.writeValueAsString(outputText);
      return """
          {
            "id": "resp_123",
            "model": "gpt-6-luna-2026-10-01",
            "status": "completed",
            "output": [
              {"type": "reasoning", "summary": []},
              {"type": "message", "role": "assistant",
               "content": [{"type": "output_text", "text": %s, "annotations": []}]}
            ],
            "usage": {"input_tokens": 812, "output_tokens": 40, "total_tokens": 852}
          }
          """
          .formatted(text);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Failure failure(ImageReadingResult result) {
    assertThat(result).isInstanceOf(Failure.class);
    return (Failure) result;
  }
}
