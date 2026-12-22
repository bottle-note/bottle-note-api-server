package app.bottlenote.vision.client;

import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.CandidatePick;
import app.bottlenote.vision.domain.CandidatePicker;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.external.decision.DecisionClient;
import app.external.decision.dto.request.DecisionQuestion;
import app.external.decision.dto.request.DecisionRequest;
import app.external.decision.dto.response.DecisionAnswer;
import app.external.decision.dto.response.DecisionResult;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * 결정 모델의 선택지 질문으로 사진이 후보 중 어느 제품인지 고른다.
 *
 * <p>선택지 키는 판단에 아무 뜻이 없는 기호(A, B, ...)를 쓴다. 주류 ID는 숙성 연수나 순위와 섞여 읽힐 수 있어서다. 선택지 순서는 글자 점수 순서를 그대로
 * 따르면 모델이 1위를 추인하기 쉬우므로 사진 지문으로 섞는다. 같은 사진은 같은 순서로 묻는다.
 */
@Component
public class DecisionCandidatePicker implements CandidatePicker {
  static final String QUESTION_KEY = "candidate_pick";
  static final String NONE = "NONE";
  static final String AMBIGUOUS = "AMBIGUOUS";
  private static final String KEYS = "ABCDEFGHIJ";

  private final DecisionClient decisionClient;
  private final String instructions;

  public DecisionCandidatePicker(
      DecisionClient decisionClient,
      @Value("classpath:vision/prompts/candidate-pick.txt") Resource instructions) {
    this.decisionClient = decisionClient;
    this.instructions = Prompts.read(instructions);
  }

  @Override
  public CandidatePick pick(NormalizedPhoto photo, List<CandidateAlcohol> candidates) {
    return pick(photo, candidates, () -> {});
  }

  @Override
  public CandidatePick pick(
      NormalizedPhoto photo, List<CandidateAlcohol> candidates, Runnable beforeSend) {
    Map<String, CandidateAlcohol> keyed = keyed(photo.fingerprint(), candidates);
    Map<String, String> options = new LinkedHashMap<>();
    keyed.forEach((key, candidate) -> options.put(key, describe(candidate)));
    options.put(NONE, "사진의 제품이 위 후보 중에 없습니다");
    options.put(AMBIGUOUS, "사진만으로는 둘 이상의 후보를 구분할 수 없습니다");
    DecisionQuestion.Choice question = new DecisionQuestion.Choice(instructions, options);
    DecisionResult result =
        decisionClient.evaluate(
            DecisionRequest.of(photo.toInputImage(), QUESTION_KEY, question), beforeSend);
    return switch (result) {
      case DecisionResult.Failure failure ->
          new CandidatePick.Unavailable(
              failure.type().name(),
              ModelUsage.none(),
              Exchanges.decisionFailure(question, failure));
      case DecisionResult.Success success -> toPick(question, success, keyed);
    };
  }

  private static CandidatePick toPick(
      DecisionQuestion.Choice question,
      DecisionResult.Success success,
      Map<String, CandidateAlcohol> keyed) {
    ModelUsage usage =
        new ModelUsage(success.usage().inputTokens(), success.usage().outputTokens());
    if (!(success.answers().get(QUESTION_KEY) instanceof DecisionAnswer.Choice answer)
        || !(keyed.containsKey(answer.choice())
            || NONE.equals(answer.choice())
            || AMBIGUOUS.equals(answer.choice()))) {
      return new CandidatePick.Unavailable(
          "INVALID_ANSWER",
          usage,
          Exchanges.decision(question, QUESTION_KEY, success, "INVALID_ANSWER"));
    }
    Map<Long, Double> probabilities = new HashMap<>();
    keyed.forEach(
        (key, candidate) -> {
          Double probability = answer.probabilities().get(key);
          if (probability != null) probabilities.put(candidate.alcoholId(), probability);
        });
    CandidateAlcohol chosen = keyed.get(answer.choice());
    return new CandidatePick.Picked(
        chosen == null ? null : chosen.alcoholId(),
        answer.probabilities().getOrDefault(NONE, 0.0),
        answer.probabilities().getOrDefault(AMBIGUOUS, 0.0),
        probabilities,
        usage,
        Exchanges.decision(question, QUESTION_KEY, success, null));
  }

  private static Map<String, CandidateAlcohol> keyed(
      String seed, List<CandidateAlcohol> candidates) {
    List<CandidateAlcohol> shuffled =
        candidates.stream()
            .limit(KEYS.length())
            .sorted(
                Comparator.comparingInt(
                        (CandidateAlcohol candidate) ->
                            (seed + ":" + candidate.alcoholId()).hashCode())
                    .thenComparingLong(CandidateAlcohol::alcoholId))
            .toList();
    Map<String, CandidateAlcohol> keyed = new LinkedHashMap<>();
    for (int i = 0; i < shuffled.size(); i++) {
      keyed.put(String.valueOf(KEYS.charAt(i)), shuffled.get(i));
    }
    return keyed;
  }

  static String describe(CandidateAlcohol candidate) {
    return "한글명 %s / 영문명 %s / 숙성 연수 %s / 캐스크 %s"
        .formatted(
            orUnknown(candidate.korName(), "정보 없음"),
            orUnknown(candidate.engName(), "정보 없음"),
            ageText(candidate.age()),
            orUnknown(candidate.cask(), "정보 없음"));
  }

  private static String ageText(String age) {
    if (age == null || age.isBlank() || !age.strip().matches("\\d{1,2}")) return "표기 없음";
    return Integer.parseInt(age.strip()) + "년";
  }

  private static String orUnknown(String value, String unknown) {
    return value == null || value.isBlank() ? unknown : value.strip();
  }
}
