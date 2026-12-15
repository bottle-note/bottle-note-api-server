package app.bottlenote.vision.domain;

import app.external.media.InputImage;

/**
 * 전처리를 통과해 다시 인코딩한 JPEG. 저장과 모델 호출에는 이 바이트만 쓴다.
 *
 * @param fingerprint 업로드 원본 바이트의 SHA-256
 */
public record NormalizedPhoto(String fingerprint, byte[] jpeg, int width, int height) {

  public NormalizedPhoto {
    jpeg = jpeg.clone();
  }

  @Override
  public byte[] jpeg() {
    return jpeg.clone();
  }

  public InputImage toInputImage() {
    return InputImage.jpeg(jpeg);
  }

  // 로그에 바이트가 그대로 찍히지 않도록 크기만 남긴다
  @Override
  public String toString() {
    return "NormalizedPhoto[fingerprint=%s, %dx%d, bytes=%d]"
        .formatted(fingerprint, width, height, jpeg.length);
  }
}
