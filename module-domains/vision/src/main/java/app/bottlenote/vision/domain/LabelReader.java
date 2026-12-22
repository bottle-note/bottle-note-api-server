package app.bottlenote.vision.domain;

import app.external.media.InputImage;

/** 라벨을 구조화된 값으로 읽는 외부 모델 포트. */
public interface LabelReader {

  LabelReading read(InputImage photo);

  default LabelReading read(InputImage photo, Runnable beforeSend) {
    beforeSend.run();
    return read(photo);
  }

  /** 판독 캐시 키에 쓰는 설정 모델. */
  String model();

  /** 판독 캐시 키에 쓰는 지시문과 출력 스키마의 지문. */
  String promptVersion();
}
