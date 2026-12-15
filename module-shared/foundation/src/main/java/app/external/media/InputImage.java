package app.external.media;

import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;

/**
 * 외부 모델에 평가 대상으로 보내는 이미지. 형식 검증과 재인코딩은 호출 측 책임이며 이 타입은 바이트와 미디어 타입만 싣는다.
 *
 * @param data 이미지 바이트
 * @param mediaType {@code image/jpeg} 같은 이미지 미디어 타입
 */
public record InputImage(byte[] data, String mediaType) {
  public static final String JPEG = "image/jpeg";

  public InputImage {
    if (data == null || data.length == 0) {
      throw new IllegalArgumentException("이미지 바이트는 비어 있을 수 없습니다");
    }
    Objects.requireNonNull(mediaType, "mediaType은 필수입니다");
    if (!mediaType.startsWith("image/")) {
      throw new IllegalArgumentException("이미지 미디어 타입이 아닙니다: " + mediaType);
    }
    data = data.clone();
  }

  public static InputImage jpeg(byte[] data) {
    return new InputImage(data, JPEG);
  }

  @Override
  public byte[] data() {
    return data.clone();
  }

  /** OpenAI 입력 형식이 받는 base64 data URL로 바꾼다. */
  public String toDataUrl() {
    return "data:" + mediaType + ";base64," + Base64.getEncoder().encodeToString(data);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof InputImage image
        && mediaType.equals(image.mediaType)
        && Arrays.equals(data, image.data);
  }

  @Override
  public int hashCode() {
    return 31 * mediaType.hashCode() + Arrays.hashCode(data);
  }

  // 로그에 바이트가 그대로 찍히지 않도록 크기만 남긴다
  @Override
  public String toString() {
    return "InputImage[mediaType=" + mediaType + ", bytes=" + data.length + "]";
  }
}
