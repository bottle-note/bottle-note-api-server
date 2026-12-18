package app.bottlenote.vision.client;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.vision.constant.PhotoGateChoice;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.PhotoGateVerdict;
import app.external.decision.dto.request.DecisionQuestion;
import app.external.decision.dto.request.DecisionRequest;
import app.external.decision.dto.response.DecisionAnswer;
import app.external.decision.dto.response.DecisionFailureType;
import app.external.decision.dto.response.DecisionResult;
import app.external.decision.dto.response.DecisionUsage;
import app.external.decision.fixture.FakeDecisionClient;
import app.external.media.InputImage;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

@Tag("unit")
@DisplayName("[unit] [client] 결정 모델 기반 사진 판정")
class DecisionPhotoGateTest {
  private static final InputImage PHOTO = InputImage.jpeg(new byte[] {1, 2, 3});

  private final FakeDecisionClient client = new FakeDecisionClient();
  private final DecisionPhotoGate gate =
      new DecisionPhotoGate(client, new ClassPathResource("vision/prompts/photo-quality.txt"));

  @Test
  @DisplayName("사진을 평가 대상으로 싣고 네 선택지 질문을 보낸 뒤 고른 선택지의 확률을 돌려준다")
  void 사진을_판정할_수_있다() {
    client.willReturn(success("NO_BOTTLE", Map.of("NO_BOTTLE", 0.95, "UNCERTAIN", 0.05)));

    PhotoGateVerdict verdict = gate.judge(PHOTO);

    DecisionRequest request = client.requests().getFirst();
    assertThat(request.state()).isEqualTo(PHOTO);
    DecisionQuestion.Choice question =
        (DecisionQuestion.Choice) request.questions().get(DecisionPhotoGate.QUESTION_KEY);
    assertThat(question.options())
        .containsOnlyKeys("READY", "NO_BOTTLE", "UNREADABLE_LABEL", "UNCERTAIN");
    assertThat(question.instructions()).startsWith("사진 속 주류 병에서 제품 검색에 사용할 라벨 단서를");
    assertThat(verdict)
        .usingRecursiveComparison()
        .ignoringFields("exchange")
        .isEqualTo(
            new PhotoGateVerdict.Judged(PhotoGateChoice.NO_BOTTLE, 0.95, new ModelUsage(40, 2)));
    assertThat(verdict.exchange().choice()).isEqualTo("NO_BOTTLE");
    assertThat(verdict.exchange().probabilities()).containsEntry("NO_BOTTLE", 0.95);
    assertThat(verdict.exchange().options())
        .containsOnlyKeys("READY", "NO_BOTTLE", "UNREADABLE_LABEL", "UNCERTAIN");
    assertThat(verdict.exchange().instructions()).isEqualTo(question.instructions());
    assertThat(verdict.exchange().model()).isEqualTo("decision-model");
  }

  @Test
  @DisplayName("공급자 실패는 예외 대신 판정 불가로 돌려준다")
  void 공급자_실패를_판정_불가로_돌려준다() {
    client.willReturn(DecisionResult.Failure.of(DecisionFailureType.TIMEOUT, "timeout"));

    assertThat(gate.judge(PHOTO))
        .usingRecursiveComparison()
        .ignoringFields("exchange")
        .isEqualTo(new PhotoGateVerdict.Unavailable("TIMEOUT", ModelUsage.none()));
  }

  @Test
  @DisplayName("모르는 선택지나 고른 선택지의 확률이 없는 응답은 판정 불가로 돌려준다")
  void 계약과_다른_응답을_판정_불가로_돌려준다() {
    client.willReturn(success("BLURRY", Map.of("BLURRY", 0.9)));
    PhotoGateVerdict unknown = gate.judge(PHOTO);
    client.willReturn(success("READY", Map.of("UNCERTAIN", 0.1)));
    PhotoGateVerdict missing = gate.judge(PHOTO);

    assertThat(unknown).isInstanceOf(PhotoGateVerdict.Unavailable.class);
    assertThat(missing).isInstanceOf(PhotoGateVerdict.Unavailable.class);
  }

  @ParameterizedTest(name = "확률 {0}")
  @ValueSource(doubles = {1.5, -0.1, Double.NaN, Double.POSITIVE_INFINITY})
  @DisplayName("고른 선택지의 확률이 유한한 0 이상 1 이하가 아니면 판정 불가로 돌려준다")
  void 범위를_벗어난_확률은_판정_불가다(double probability) {
    client.willReturn(success("NO_BOTTLE", Map.of("NO_BOTTLE", probability)));

    assertThat(gate.judge(PHOTO))
        .usingRecursiveComparison()
        .ignoringFields("exchange")
        .isEqualTo(new PhotoGateVerdict.Unavailable("INVALID_ANSWER", new ModelUsage(40, 2)));
  }

  @Test
  @DisplayName("결과를 정하지 않은 결정 모델은 NOT_CONFIGURED로 판정 불가가 된다")
  void 미설정_결정_모델은_판정_불가다() {
    assertThat(new DecisionPhotoGate(new FakeDecisionClient(), prompt()).judge(PHOTO))
        .usingRecursiveComparison()
        .ignoringFields("exchange")
        .isEqualTo(new PhotoGateVerdict.Unavailable("NOT_CONFIGURED", ModelUsage.none()));
  }

  private static ClassPathResource prompt() {
    return new ClassPathResource("vision/prompts/photo-quality.txt");
  }

  private static DecisionResult success(String choice, Map<String, Double> probabilities) {
    return new DecisionResult.Success(
        "decision-model",
        Map.of(
            DecisionPhotoGate.QUESTION_KEY, new DecisionAnswer.Choice(choice, probabilities, 0.92)),
        new DecisionUsage(40, 2));
  }
}
