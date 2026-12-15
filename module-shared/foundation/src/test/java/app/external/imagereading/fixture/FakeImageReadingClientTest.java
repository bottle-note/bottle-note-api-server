package app.external.imagereading.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.imagereading.dto.response.ImageReadingFailureType;
import app.external.imagereading.dto.response.ImageReadingResult;
import app.external.media.InputImage;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("FakeImageReadingClient 단위 테스트")
class FakeImageReadingClientTest {
  private static final ImageReadingRequest REQUEST =
      new ImageReadingRequest(
          "라벨을 읽어라",
          InputImage.jpeg(new byte[] {(byte) 0xFF, (byte) 0xD8}),
          "bottle_label",
          Map.of("type", "object"));

  @Test
  @DisplayName("넣은 결과를 순서대로 돌려주고 마지막 결과를 반복하며 받은 요청을 기록한다")
  void 넣은_결과를_순서대로_돌려줄_수_있다() {
    FakeImageReadingClient fake =
        new FakeImageReadingClient()
            .willFail(ImageReadingFailureType.TIMEOUT)
            .willSucceed("{\"name\":\"x\"}");

    ImageReadingResult first = fake.read(REQUEST);
    ImageReadingResult second = fake.read(REQUEST);
    ImageReadingResult third = fake.read(REQUEST);

    assertThat(first)
        .isInstanceOfSatisfying(
            ImageReadingResult.Failure.class,
            failure -> assertThat(failure.type()).isEqualTo(ImageReadingFailureType.TIMEOUT));
    assertThat(second)
        .isInstanceOfSatisfying(
            ImageReadingResult.Success.class,
            success -> assertThat(success.outputJson()).isEqualTo("{\"name\":\"x\"}"));
    assertThat(third).isEqualTo(second);
    assertThat(fake.requests()).containsExactly(REQUEST, REQUEST, REQUEST);
  }

  @Test
  @DisplayName("설정 모델 식별자의 기본값을 돌려주고 바꾼 값은 clear로 되돌린다")
  void 설정_모델_식별자를_바꿀_수_있다() {
    FakeImageReadingClient fake = new FakeImageReadingClient().useModelIdentifier("fake:other");
    String changed = fake.modelIdentifier();
    fake.clear();

    assertThat(changed).isEqualTo("fake:other");
    assertThat(fake.modelIdentifier()).isEqualTo(FakeImageReadingClient.DEFAULT_MODEL_IDENTIFIER);
  }

  @Test
  @DisplayName("결과를 넣지 않으면 NOT_CONFIGURED 실패를 돌려준다")
  void 결과가_없으면_미설정_실패를_돌려준다() {
    ImageReadingResult result = new FakeImageReadingClient().read(REQUEST);

    assertThat(result)
        .isInstanceOfSatisfying(
            ImageReadingResult.Failure.class,
            failure ->
                assertThat(failure.type()).isEqualTo(ImageReadingFailureType.NOT_CONFIGURED));
  }
}
