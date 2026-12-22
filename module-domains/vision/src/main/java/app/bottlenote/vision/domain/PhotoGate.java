package app.bottlenote.vision.domain;

import app.external.media.InputImage;

/** 사진이 라벨 판독에 쓸 만한지 판정하는 외부 모델 포트. */
public interface PhotoGate {

  default PhotoGateVerdict judge(InputImage photo) {
    return judge(photo, () -> {});
  }

  /** 요청 준비가 끝난 뒤 실제 전송 직전에 beforeSend를 실행한다. */
  PhotoGateVerdict judge(InputImage photo, Runnable beforeSend);
}
