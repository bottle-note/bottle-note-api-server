package app.bottlenote.vision.client;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.ModelUsage;
import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.imagereading.dto.response.ImageReadingFailureType;
import app.external.imagereading.fixture.FakeImageReadingClient;
import app.external.imagereading.openai.config.OpenAiImageReadingProperties;
import app.external.media.InputImage;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ClassPathResource;

@Tag("unit")
@DisplayName("[unit] [client] 이미지 판독 기반 라벨 판독")
class ImageReadingLabelReaderTest {
  private static final InputImage PHOTO = InputImage.jpeg(new byte[] {1, 2, 3});

  private final FakeImageReadingClient client = new FakeImageReadingClient();
  private final ImageReadingLabelReader reader = reader(client);

  @Test
  @DisplayName("모델 응답에 캐스크·에디션·빈티지를 담고 이전 형식의 응답도 읽는다")
  void 모델_응답에_캐스크_에디션_빈티지를_담고_기존_응답도_읽는다() {
    client
        .willSucceed(
            """
            {"bottle":true,"labelLegible":true,"englishName":"GlenAllachie 8yo","koreanName":"",
            "visibleText":"OLOROSO CASK, ECHOES OF ALBA, VINTAGE 2008",
            "caskText":"Oloroso Cask","editionText":"Echoes of Alba","vintageText":"2008"}
            """)
        .willSucceed(
            """
            {"bottle":true,"labelLegible":true,"englishName":"GlenAllachie 8yo","koreanName":"","visibleText":""}
            """);

    BottleLabel modelLabel = ((LabelReading.Read) reader.read(PHOTO)).label();
    BottleLabel oldLabel = ((LabelReading.Read) reader.read(PHOTO)).label();

    @SuppressWarnings("unchecked")
    Map<String, Object> properties =
        (Map<String, Object>) ImageReadingLabelReader.SCHEMA.get("properties");
    assertThat(properties).containsKeys("caskText", "editionText", "vintageText");
    assertThat(modelLabel.caskText()).isEqualTo("Oloroso Cask");
    assertThat(modelLabel.editionText()).isEqualTo("Echoes of Alba");
    assertThat(modelLabel.vintageText()).isEqualTo("2008");
    assertThat(oldLabel.editionText()).isNull();
  }

  @Test
  @DisplayName("판독 지시문, 사진, 스키마를 요청에 싣고 응답한 모델과 토큰을 돌려준다")
  void 판독_요청을_만들_수_있다() {
    client.willSucceed(
        """
        {"bottle":true,"labelLegible":false,"englishName":"","koreanName":"","visibleText":"",
        "caskText":"","editionText":"","vintageText":""}
        """);

    LabelReading reading = reader.read(PHOTO);

    ImageReadingRequest request = client.requests().getFirst();
    assertThat(request.image()).isEqualTo(PHOTO);
    assertThat(request.schemaName()).isEqualTo("bottle_label");
    assertThat(request.instructions()).startsWith("사진 속 주류 병의 라벨을 판독합니다.");
    assertThat(reading)
        .isEqualTo(
            new LabelReading.Read(
                new BottleLabel(true, false, "", "", "", "", "", ""),
                FakeImageReadingClient.DEFAULT_MODEL,
                new ModelUsage(100, 20)));
  }

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource({
    "NOT_CONFIGURED, READER_NOT_CONFIGURED",
    "TIMEOUT, READER_UNAVAILABLE",
    "RATE_LIMITED, READER_UNAVAILABLE",
    "REFUSED, READER_REJECTED",
    "UNAUTHORIZED, READER_REJECTED",
    "INVALID_RESPONSE, INVALID_LABEL_OUTPUT",
    "INCOMPLETE, INVALID_LABEL_OUTPUT"
  })
  @DisplayName("판독 공급자의 실패를 다시 시도할 수 있는지에 따라 실패 사유로 바꾼다")
  void 공급자_실패를_실패_사유로_바꾼다(ImageReadingFailureType type, VisionFailureReason reason) {
    client.willFail(type);

    assertThat(reader.read(PHOTO))
        .isInstanceOfSatisfying(
            LabelReading.Failed.class, failed -> assertThat(failed.reason()).isEqualTo(reason));
  }

  @Test
  @DisplayName("출력이 라벨 형식이 아니면 INVALID_LABEL_OUTPUT으로 실패한다")
  void 라벨_형식이_아닌_출력을_거부한다() {
    client.willSucceed("[1, 2]");

    assertThat(reader.read(PHOTO))
        .isInstanceOfSatisfying(
            LabelReading.Failed.class,
            failed ->
                assertThat(failed.reason()).isEqualTo(VisionFailureReason.INVALID_LABEL_OUTPUT));
  }

  @Test
  @DisplayName("캐시 키의 모델은 설정 모델이고 프롬프트 버전은 Pod가 달라도 같다")
  void 캐시_키는_설정_모델과_고정된_프롬프트_버전이다() {
    ImageReadingLabelReader other = reader(new FakeImageReadingClient());

    assertThat(reader.model()).isEqualTo(new OpenAiImageReadingProperties().getModel());
    assertThat(reader.promptVersion()).hasSize(16).isEqualTo(other.promptVersion());
  }

  private static ImageReadingLabelReader reader(FakeImageReadingClient client) {
    return new ImageReadingLabelReader(
        client,
        new ObjectMapper(),
        new OpenAiImageReadingProperties(),
        new ClassPathResource("vision/prompts/bottle-label.txt"));
  }
}
