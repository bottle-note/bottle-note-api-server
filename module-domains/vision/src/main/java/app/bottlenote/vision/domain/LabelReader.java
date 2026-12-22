package app.bottlenote.vision.domain;

import app.external.media.InputImage;

/** 라벨을 구조화된 값으로 읽는 외부 모델 포트. */
public interface LabelReader {

  default LabelReading read(InputImage photo) {
    return read(photo, () -> {});
  }

  /** 요청 준비가 끝난 뒤 실제 전송 직전에 beforeSend를 실행한다. */
  LabelReading read(InputImage photo, Runnable beforeSend);

  /** 판독 캐시 키에 쓰는 설정 모델. */
  String model();

  /** 판독 캐시 키에 쓰는 지시문과 출력 스키마의 지문. */
  String promptVersion();
}
