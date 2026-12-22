package app.bottlenote.vision.domain;

import app.external.media.InputImage;

/** 사진이 라벨 판독에 쓸 만한지 판정하는 외부 모델 포트. */
public interface PhotoGate {

  PhotoGateVerdict judge(InputImage photo);

  default PhotoGateVerdict judge(InputImage photo, Runnable beforeSend) {
    beforeSend.run();
    return judge(photo);
  }
}
