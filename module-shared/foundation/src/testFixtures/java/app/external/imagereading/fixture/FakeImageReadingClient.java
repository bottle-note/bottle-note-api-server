package app.external.imagereading.fixture;

import app.external.imagereading.ImageReadingClient;
import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.imagereading.dto.response.ImageReadingFailureType;
import app.external.imagereading.dto.response.ImageReadingResult;
import app.external.imagereading.dto.response.ImageReadingUsage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * ImageReadingClient의 테스트 더블. 미리 넣은 결과를 순서대로 돌려주고 받은 요청을 기록한다.
 *
 * <p>넣은 결과가 모두 소비되면 마지막 결과를 반복한다. 아무 결과도 넣지 않았으면 운영 구현의 API Key 미설정과 같은 NOT_CONFIGURED 실패를 돌려준다.
 */
public class FakeImageReadingClient implements ImageReadingClient {
  public static final String DEFAULT_MODEL = "fake-image-reader";
  public static final String DEFAULT_MODEL_IDENTIFIER = "fake:" + DEFAULT_MODEL;

  private final Deque<ImageReadingResult> results = new ArrayDeque<>();
  private final List<ImageReadingRequest> requests = new ArrayList<>();
  private String modelIdentifier = DEFAULT_MODEL_IDENTIFIER;
  private ImageReadingResult last =
      ImageReadingResult.Failure.of(ImageReadingFailureType.NOT_CONFIGURED, "결과를 설정하지 않았습니다");

  @Override
  public ImageReadingResult read(ImageReadingRequest request, Runnable beforeSend) {
    requests.add(Objects.requireNonNull(request, "request는 필수입니다"));
    if (!results.isEmpty()) {
      last = results.poll();
    }
    if (!(last instanceof ImageReadingResult.Failure failure
        && failure.type() == ImageReadingFailureType.NOT_CONFIGURED)) {
      beforeSend.run();
    }
    return last;
  }

  @Override
  public String modelIdentifier() {
    return modelIdentifier;
  }

  /** 설정 모델을 바꾼 상황을 흉내 낸다. */
  public FakeImageReadingClient useModelIdentifier(String modelIdentifier) {
    this.modelIdentifier = Objects.requireNonNull(modelIdentifier, "modelIdentifier는 필수입니다");
    return this;
  }

  /** 다음 호출에 돌려줄 결과를 넣는다. */
  public FakeImageReadingClient willReturn(ImageReadingResult result) {
    results.add(Objects.requireNonNull(result, "result는 필수입니다"));
    return this;
  }

  /** 다음 호출에 출력 JSON을 담은 성공 결과를 돌려준다. */
  public FakeImageReadingClient willSucceed(String outputJson) {
    return willReturn(
        new ImageReadingResult.Success(
            "resp_fake_" + (requests.size() + results.size() + 1),
            DEFAULT_MODEL,
            new ImageReadingUsage(100, 20, 120),
            outputJson));
  }

  /** 다음 호출에 지정한 유형의 실패를 돌려준다. */
  public FakeImageReadingClient willFail(ImageReadingFailureType type) {
    return willReturn(ImageReadingResult.Failure.of(type, type.getDescription()));
  }

  public List<ImageReadingRequest> requests() {
    return List.copyOf(requests);
  }

  public int callCount() {
    return requests.size();
  }

  public void clear() {
    results.clear();
    requests.clear();
    modelIdentifier = DEFAULT_MODEL_IDENTIFIER;
    last = ImageReadingResult.Failure.of(ImageReadingFailureType.NOT_CONFIGURED, "결과를 설정하지 않았습니다");
  }
}
