package app.external.decision.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import app.external.decision.dto.request.DecisionQuestion;
import app.external.decision.dto.request.DecisionRequest;
import app.external.decision.dto.response.DecisionFailureType;
import app.external.decision.dto.response.DecisionResult;
import app.external.decision.dto.response.DecisionUsage;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("FakeDecisionClient 단위 테스트")
class FakeDecisionClientTest {
  private static final DecisionRequest REQUEST =
      DecisionRequest.of("state", "q", new DecisionQuestion.Noul("맞는가"));

  @Test
  @DisplayName("결과를 정하지 않으면 NOT_CONFIGURED 실패를 돌려주고 요청을 기록한다")
  void 결과가_없으면_미설정_실패를_돌려준다() {
    FakeDecisionClient fake = new FakeDecisionClient();

    DecisionResult result = fake.evaluate(REQUEST);

    assertThat(result)
        .isInstanceOfSatisfying(
            DecisionResult.Failure.class,
            failure -> assertThat(failure.type()).isEqualTo(DecisionFailureType.NOT_CONFIGURED));
    assertThat(fake.requests()).containsExactly(REQUEST);
  }

  @Test
  @DisplayName("정한 결과를 돌려주고 clear로 미설정 상태와 빈 기록으로 되돌린다")
  void 정한_결과를_돌려줄_수_있다() {
    DecisionResult success = new DecisionResult.Success("m", Map.of(), DecisionUsage.empty());
    FakeDecisionClient fake = new FakeDecisionClient().willReturn(success);

    DecisionResult first = fake.evaluate(REQUEST);
    fake.clear();

    assertThat(first).isEqualTo(success);
    assertThat(fake.requests()).isEmpty();
    assertThat(fake.evaluate(REQUEST)).isInstanceOf(DecisionResult.Failure.class);
  }
}
