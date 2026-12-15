package app.bottlenote.vision.service.photo;

import java.awt.geom.AffineTransform;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * JPEG EXIF의 회전 방향(태그 0x0112). ImageIO는 이 값을 픽셀에 반영하지 않으므로 다시 인코딩하기 전에 직접 반영한다.
 *
 * <p>EXIF가 없거나 읽을 수 없으면 회전하지 않는다.
 */
final class ExifOrientation {
  static final int NORMAL = 1;

  private static final int MARKER_SOS = 0xDA;
  private static final int MARKER_APP1 = 0xE1;
  private static final int TAG_ORIENTATION = 0x0112;
  private static final int TIFF_HEADER_LENGTH = 8;
  private static final int IFD_ENTRY_LENGTH = 12;
  private static final byte[] EXIF_HEADER = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);

  private ExifOrientation() {}

  static int read(byte[] jpeg) {
    int offset = 2;
    while (offset + 4 <= jpeg.length && (jpeg[offset] & 0xFF) == 0xFF) {
      int marker = jpeg[offset + 1] & 0xFF;
      int length = ((jpeg[offset + 2] & 0xFF) << 8) | (jpeg[offset + 3] & 0xFF);
      if (marker == MARKER_SOS || length < 2 || offset + 2 + length > jpeg.length) {
        return NORMAL;
      }
      int payload = offset + 4;
      int payloadLength = length - 2;
      if (marker == MARKER_APP1
          && payloadLength >= EXIF_HEADER.length
          && startsWithExif(jpeg, payload)) {
        return readTiff(
            ByteBuffer.wrap(jpeg, payload + EXIF_HEADER.length, payloadLength - EXIF_HEADER.length)
                .slice());
      }
      offset += 2 + length;
    }
    return NORMAL;
  }

  /** 원본 크기 기준으로 회전 방향을 바로 세우는 변환. 회전 후 가로세로가 바뀌는지는 {@link #swapsAxes(int)}로 판단한다. */
  static AffineTransform transform(int orientation, int width, int height) {
    return switch (orientation) {
      case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);
      case 3 -> new AffineTransform(-1, 0, 0, -1, width, height);
      case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);
      case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
      case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);
      case 7 -> new AffineTransform(0, -1, -1, 0, height, width);
      case 8 -> new AffineTransform(0, -1, 1, 0, 0, width);
      default -> new AffineTransform();
    };
  }

  static boolean swapsAxes(int orientation) {
    return orientation >= 5 && orientation <= 8;
  }

  private static boolean startsWithExif(byte[] jpeg, int offset) {
    if (offset + EXIF_HEADER.length > jpeg.length) {
      return false;
    }
    for (int i = 0; i < EXIF_HEADER.length; i++) {
      if (jpeg[offset + i] != EXIF_HEADER[i]) {
        return false;
      }
    }
    return true;
  }

  // 오프셋과 개수는 손상된 값일 수 있으므로 long으로 계산해 버퍼 안인지 먼저 확인한다
  private static int readTiff(ByteBuffer tiff) {
    if (tiff.remaining() < TIFF_HEADER_LENGTH) {
      return NORMAL;
    }
    tiff.order(tiff.get(0) == 'M' ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
    long ifd = Integer.toUnsignedLong(tiff.getInt(4));
    if (ifd + 2 > tiff.limit()) {
      return NORMAL;
    }
    int entries = tiff.getShort((int) ifd) & 0xFFFF;
    for (int i = 0; i < entries; i++) {
      long entry = ifd + 2 + (long) i * IFD_ENTRY_LENGTH;
      if (entry + IFD_ENTRY_LENGTH > tiff.limit()) {
        return NORMAL;
      }
      if ((tiff.getShort((int) entry) & 0xFFFF) == TAG_ORIENTATION) {
        int value = tiff.getShort((int) entry + 8) & 0xFFFF;
        return value >= 1 && value <= 8 ? value : NORMAL;
      }
    }
    return NORMAL;
  }
}
