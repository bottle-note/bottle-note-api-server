package app.bottlenote.vision.client;

import app.bottlenote.vision.domain.LlmExchange;
import app.bottlenote.vision.service.Sha256;
import app.external.decision.dto.request.DecisionQuestion;
import app.external.decision.dto.response.DecisionAnswer;
import app.external.decision.dto.response.DecisionResult;
import java.nio.charset.StandardCharsets;

/** 결정 모델 호출의 요청과 응답을 분석 기록용 값으로 바꾼다. */
final class Exchanges {

  private Exchanges() {}

  static String version(String source) {
    return Sha256.hex(source.getBytes(StandardCharsets.UTF_8)).substring(0, 16);
  }

  static LlmExchange decisionFailure(
      DecisionQuestion.Choice question, DecisionResult.Failure failure) {
    return new LlmExchange(
        null,
        version(question.instructions()),
        question.instructions(),
        question.options(),
        null,
        null,
        null,
        null,
        failure.type().name() + (failure.message() == null ? "" : ": " + failure.message()));
  }

  /**
   * @param failure 응답은 받았지만 받아들이지 않은 이유. 받아들였으면 비어 있다
   */
  static LlmExchange decision(
      DecisionQuestion.Choice question,
      String key,
      DecisionResult.Success success,
      String failure) {
    DecisionAnswer answer = success.answers().get(key);
    DecisionAnswer.Choice choice = answer instanceof DecisionAnswer.Choice c ? c : null;
    return new LlmExchange(
        success.model(),
        version(question.instructions()),
        question.instructions(),
        question.options(),
        choice == null ? null : choice.choice(),
        choice == null ? null : choice.probabilities(),
        choice == null ? null : choice.confidence(),
        null,
        failure);
  }
}
