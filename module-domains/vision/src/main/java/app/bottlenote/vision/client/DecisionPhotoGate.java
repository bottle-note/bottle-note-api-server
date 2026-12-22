package app.bottlenote.vision.client;

import app.bottlenote.vision.constant.PhotoGateChoice;
import app.bottlenote.vision.domain.ModelUsage;
import app.bottlenote.vision.domain.PhotoGate;
import app.bottlenote.vision.domain.PhotoGateVerdict;
import app.external.decision.DecisionClient;
import app.external.decision.dto.request.DecisionQuestion;
import app.external.decision.dto.request.DecisionRequest;
import app.external.decision.dto.response.DecisionAnswer;
import app.external.decision.dto.response.DecisionResult;
import app.external.media.InputImage;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/** 결정 모델의 선택지 질문으로 사진을 판정한다. 선택지의 설명은 지시문이 소유한다. */
@Component
public class DecisionPhotoGate implements PhotoGate {
  static final String QUESTION_KEY = "photo_quality";

  private final DecisionClient decisionClient;
  private final DecisionQuestion.Choice question;

  public DecisionPhotoGate(
      DecisionClient decisionClient,
      @Value("classpath:vision/prompts/photo-quality.txt") Resource instructions) {
    this.decisionClient = decisionClient;
    this.question = new DecisionQuestion.Choice(Prompts.read(instructions), choiceOptions());
  }

  @Override
  public PhotoGateVerdict judge(InputImage photo) {
    return judge(photo, () -> {});
  }

  @Override
  public PhotoGateVerdict judge(InputImage photo, Runnable beforeSend) {
    DecisionResult result =
        decisionClient.evaluate(DecisionRequest.of(photo, QUESTION_KEY, question), beforeSend);
    return switch (result) {
      case DecisionResult.Failure failure ->
          new PhotoGateVerdict.Unavailable(
              failure.type().name(),
              ModelUsage.none(),
              Exchanges.decisionFailure(question, failure));
      case DecisionResult.Success success -> toVerdict(success);
    };
  }

  private PhotoGateVerdict toVerdict(DecisionResult.Success success) {
    ModelUsage usage =
        new ModelUsage(success.usage().inputTokens(), success.usage().outputTokens());
    if (!(success.answers().get(QUESTION_KEY) instanceof DecisionAnswer.Choice answer)
        || !isKnownChoice(answer.choice())
        || !isProbability(answer.probabilities().get(answer.choice()))) {
      return new PhotoGateVerdict.Unavailable(
          "INVALID_ANSWER",
          usage,
          Exchanges.decision(question, QUESTION_KEY, success, "INVALID_ANSWER"));
    }
    return new PhotoGateVerdict.Judged(
        PhotoGateChoice.valueOf(answer.choice()),
        answer.probabilities().get(answer.choice()),
        usage,
        Exchanges.decision(question, QUESTION_KEY, success, null));
  }

  private static boolean isProbability(Double value) {
    return value != null && PhotoGateVerdict.Judged.isProbability(value);
  }

  private static boolean isKnownChoice(String choice) {
    return Arrays.stream(PhotoGateChoice.values()).anyMatch(known -> known.name().equals(choice));
  }

  private static Map<String, String> choiceOptions() {
    Map<String, String> options = new LinkedHashMap<>();
    for (PhotoGateChoice choice : PhotoGateChoice.values()) {
      options.put(choice.name(), choice.name());
    }
    return options;
  }
}
