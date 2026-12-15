package app.bottlenote.vision.service.photo;

import app.bottlenote.vision.constant.VisionFailureReason;
import java.awt.image.BufferedImage;

/** 형식별 디코딩 결과. 회전 방향은 이미 픽셀에 반영돼 있다. */
sealed interface DecodeResult {

  record Decoded(BufferedImage image) implements DecodeResult {}

  record Refused(VisionFailureReason reason) implements DecodeResult {}
}
