package app.bottlenote.vision.service.photo;

/** 전처리 한도. 파일럿의 현재 값이며 ADR의 전처리 검증 항목과 같다. */
final class PhotoLimits {
  static final int MAX_UPLOAD_BYTES = 4 * 1024 * 1024;
  static final int MAX_EDGE = 10_000;
  static final long MAX_PIXELS = 50_000_000L;
  static final int OUTPUT_MAX_EDGE = 1_800;
  static final float OUTPUT_QUALITY = 0.9f;

  private PhotoLimits() {}

  static boolean withinUploadSize(int bytes) {
    return bytes <= MAX_UPLOAD_BYTES;
  }

  static boolean withinResolution(int width, int height) {
    return width > 0
        && height > 0
        && Math.max(width, height) <= MAX_EDGE
        && (long) width * height <= MAX_PIXELS;
  }
}
