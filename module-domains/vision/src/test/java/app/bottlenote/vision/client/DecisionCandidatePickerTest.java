package app.bottlenote.vision.client;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.CandidatePick;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.external.decision.dto.request.DecisionQuestion;
import app.external.decision.dto.response.DecisionAnswer;
import app.external.decision.dto.response.DecisionFailureType;
import app.external.decision.dto.response.DecisionResult;
import app.external.decision.dto.response.DecisionUsage;
import app.external.decision.fixture.FakeDecisionClient;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

@Tag("unit")
@DisplayName("[unit] [client] 결정 모델 기반 후보 고르기")
class DecisionCandidatePickerTest {
  private static final NormalizedPhoto PHOTO =
      new NormalizedPhoto("f".repeat(64), new byte[] {1, 2, 3}, 1, 1);
  private static final CandidateAlcohol TEN =
      new CandidateAlcohol(6273, "Talisker 10yo", "탈리스커 10년", "10", null);
  private static final CandidateAlcohol SKYE =
      new CandidateAlcohol(371, "Talisker Skye", "탈리스커 스카이", null, null);

  private final FakeDecisionClient client = new FakeDecisionClient();
  private final DecisionCandidatePicker picker =
      new DecisionCandidatePicker(
          client, new ClassPathResource("vision/prompts/candidate-pick.txt"));

  @Test
  @DisplayName("후보를 뜻 없는 기호 선택지로 묻고 NONE과 AMBIGUOUS를 함께 넣는다")
  void 기호_선택지로_묻는다() {
    client.willReturn(success("A", Map.of("A", 0.7, "B", 0.2, "NONE", 0.1)));

    picker.pick(PHOTO, List.of(SKYE, TEN));

    DecisionQuestion.Choice question =
        (DecisionQuestion.Choice)
            client.requests().getFirst().questions().get(DecisionCandidatePicker.QUESTION_KEY);
    assertThat(question.options()).containsOnlyKeys("A", "B", "NONE", "AMBIGUOUS");
    assertThat(question.options().values())
        .contains(
            "한글명 탈리스커 10년 / 영문명 Talisker 10yo / 숙성 연수 10년 / 캐스크 정보 없음",
            "한글명 탈리스커 스카이 / 영문명 Talisker Skye / 숙성 연수 표기 없음 / 캐스크 정보 없음");
    assertThat(question.instructions()).startsWith("사진 속 주류 병이 선택지의 후보 중 어느 제품인지 고릅니다.");
    assertThat(client.requests().getFirst().state()).isEqualTo(PHOTO.toInputImage());
  }

  @Test
  @DisplayName("같은 사진은 후보 입력 순서와 상관없이 같은 기호로 묻는다")
  void 같은_사진은_같은_순서로_묻는다() {
    client.willReturn(success("NONE", Map.of("NONE", 1.0)));

    picker.pick(PHOTO, List.of(SKYE, TEN));
    picker.pick(PHOTO, List.of(TEN, SKYE));

    assertThat(options(0)).isEqualTo(options(1));
  }

  @Test
  @DisplayName("고른 기호와 확률을 주류 ID로 바꾸고 NONE과 AMBIGUOUS 확률을 따로 돌려준다")
  void 기호를_주류_ID로_바꾼다() {
    client.willReturn(success("NONE", Map.of("NONE", 1.0)));
    picker.pick(PHOTO, List.of(SKYE, TEN));
    String tenKey = keyOf("탈리스커 10년");
    String skyeKey = keyOf("탈리스커 스카이");
    client.willReturn(
        success(tenKey, Map.of(tenKey, 0.8, skyeKey, 0.05, "NONE", 0.1, "AMBIGUOUS", 0.05)));

    CandidatePick pick = picker.pick(PHOTO, List.of(SKYE, TEN));

    assertThat(pick)
        .usingRecursiveComparison()
        .ignoringFields("exchange")
        .isEqualTo(
            new CandidatePick.Picked(
                6273L, 0.1, 0.05, Map.of(6273L, 0.8, 371L, 0.05), new ModelUsage(40, 2)));
  }

  @Test
  @DisplayName("후보가 아닌 NONE을 고르면 고른 주류는 비어 있다")
  void NONE이면_고른_주류가_없다() {
    client.willReturn(success("NONE", Map.of("NONE", 0.9, "AMBIGUOUS", 0.1)));

    CandidatePick pick = picker.pick(PHOTO, List.of(SKYE, TEN));

    assertThat(pick)
        .isInstanceOfSatisfying(
            CandidatePick.Picked.class, picked -> assertThat(picked.choice()).isNull());
  }

  @Test
  @DisplayName("공급자 실패와 알 수 없는 선택은 판정 불가로 돌려준다")
  void 실패와_알_수_없는_선택은_판정_불가다() {
    client.willReturn(DecisionResult.Failure.of(DecisionFailureType.TIMEOUT, "timeout"));
    assertThat(picker.pick(PHOTO, List.of(SKYE, TEN)))
        .usingRecursiveComparison()
        .ignoringFields("exchange")
        .isEqualTo(new CandidatePick.Unavailable("TIMEOUT", ModelUsage.none()));
    assertThat(picker.pick(PHOTO, List.of(SKYE, TEN)).exchange().failure()).startsWith("TIMEOUT");

    client.willReturn(success("Z", Map.of("Z", 1.0)));
    assertThat(picker.pick(PHOTO, List.of(SKYE, TEN)))
        .usingRecursiveComparison()
        .ignoringFields("exchange")
        .isEqualTo(new CandidatePick.Unavailable("INVALID_ANSWER", new ModelUsage(40, 2)));
  }

  private Map<String, String> options(int index) {
    return ((DecisionQuestion.Choice)
            client.requests().get(index).questions().get(DecisionCandidatePicker.QUESTION_KEY))
        .options();
  }

  private String keyOf(String korean) {
    Map<String, String> options = new HashMap<>(options(0));
    return options.entrySet().stream()
        .filter(e -> e.getValue().contains(korean + " /"))
        .findFirst()
        .orElseThrow()
        .getKey();
  }

  private static DecisionResult success(String choice, Map<String, Double> probabilities) {
    return new DecisionResult.Success(
        "decision-model",
        Map.of(
            DecisionCandidatePicker.QUESTION_KEY,
            new DecisionAnswer.Choice(choice, probabilities, 0.9)),
        new DecisionUsage(40, 2));
  }
}
