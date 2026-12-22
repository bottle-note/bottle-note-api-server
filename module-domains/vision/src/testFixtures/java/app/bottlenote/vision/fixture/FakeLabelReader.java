package app.bottlenote.vision.fixture;

import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.LabelReader;
import app.bottlenote.vision.domain.LabelReading;
import app.bottlenote.vision.domain.ModelUsage;
import app.external.media.InputImage;
import java.util.ArrayList;
import java.util.List;

/** 라벨 판독 포트의 테스트 더블. 정한 판독을 돌려주고 받은 사진을 기록한다. */
public class FakeLabelReader implements LabelReader {
  public static final String MODEL = "fake-label-reader";
  public static final String PROMPT_VERSION = "fake-prompt-v1";
  public static final ModelUsage USAGE = new ModelUsage(100, 20);

  private final List<InputImage> photos = new ArrayList<>();
  private String model = MODEL;
  private LabelReading reading =
      LabelReading.Failed.withoutResponse(
          VisionFailureReason.READER_NOT_CONFIGURED, "판독 결과를 정하지 않았습니다");

  @Override
  public LabelReading read(InputImage photo, Runnable beforeSend) {
    if (!(reading instanceof LabelReading.Failed failure
        && failure.reason() == VisionFailureReason.READER_NOT_CONFIGURED)) {
      beforeSend.run();
    }
    photos.add(photo);
    return reading;
  }

  @Override
  public String model() {
    return model;
  }

  /** 설정 모델을 바꾼 상황을 흉내 낸다. */
  public void useModel(String model) {
    this.model = model;
  }

  @Override
  public String promptVersion() {
    return PROMPT_VERSION;
  }

  public void reads(BottleLabel label) {
    reads(label, USAGE);
  }

  public void reads(BottleLabel label, ModelUsage usage) {
    this.reading = new LabelReading.Read(label, MODEL, usage);
  }

  public void fails(VisionFailureReason reason) {
    this.reading = LabelReading.Failed.withoutResponse(reason, reason.name());
  }

  /** 공급자는 응답했지만 출력을 받아들이지 않은 실패를 돌려준다. */
  public void rejectsOutput() {
    this.reading =
        new LabelReading.Failed(
            VisionFailureReason.INVALID_LABEL_OUTPUT, "형식 오류를 주입했습니다", MODEL, USAGE);
  }

  public List<InputImage> photos() {
    return List.copyOf(photos);
  }

  public int callCount() {
    return photos.size();
  }
}
