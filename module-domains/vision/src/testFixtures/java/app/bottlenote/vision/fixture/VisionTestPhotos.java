package app.bottlenote.vision.fixture;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.imageio.ImageIO;

/** 전처리와 파이프라인 테스트에 쓰는 사진 바이트. */
public final class VisionTestPhotos {
  private static final int SOF0 = 0xC0;
  private static final byte[] ICC_PROFILE_HEADER =
      "ICC_PROFILE\0".getBytes(StandardCharsets.US_ASCII);

  private VisionTestPhotos() {}

  /** 왼쪽 위 사분면만 빨간 JPEG. 회전 방향을 픽셀로 확인할 때 쓴다. */
  public static byte[] jpeg(int width, int height) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = image.createGraphics();
    graphics.setColor(Color.BLUE);
    graphics.fillRect(0, 0, width, height);
    graphics.setColor(Color.RED);
    graphics.fillRect(0, 0, Math.max(1, width / 2), Math.max(1, height / 2));
    graphics.dispose();
    try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      ImageIO.write(image, "jpeg", output);
      return output.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** SOI 바로 뒤에 회전 방향과 카메라 제조사를 담은 EXIF APP1을 넣는다. */
  public static byte[] withExif(byte[] jpeg, int orientation, String make) {
    byte[] makeBytes = (make + "\0").getBytes(StandardCharsets.US_ASCII);
    int ifdSize = 2 + 2 * 12 + 4;
    ByteBuffer tiff =
        ByteBuffer.allocate(8 + ifdSize + makeBytes.length).order(ByteOrder.BIG_ENDIAN);
    tiff.put((byte) 'M').put((byte) 'M').putShort((short) 42).putInt(8);
    tiff.putShort((short) 2);
    tiff.putShort((short) 0x010F).putShort((short) 2).putInt(makeBytes.length).putInt(8 + ifdSize);
    tiff.putShort((short) 0x0112)
        .putShort((short) 3)
        .putInt(1)
        .putShort((short) orientation)
        .putShort((short) 0);
    tiff.putInt(0);
    tiff.put(makeBytes);
    byte[] exif =
        ByteBuffer.allocate(6 + tiff.capacity())
            .put("Exif\0\0".getBytes(StandardCharsets.US_ASCII))
            .put(tiff.array())
            .array();
    ByteBuffer segment = ByteBuffer.allocate(4 + exif.length);
    segment.put((byte) 0xFF).put((byte) 0xE1).putShort((short) (exif.length + 2)).put(exif);
    return concat(
        Arrays.copyOfRange(jpeg, 0, 2), segment.array(), Arrays.copyOfRange(jpeg, 2, jpeg.length));
  }

  /** SOI 바로 뒤에 주어진 ICC 프로필을 담은 APP2 ICC_PROFILE 세그먼트 하나를 넣는다. */
  public static byte[] withIccProfile(byte[] jpeg, ICC_Profile profile) {
    byte[] data = profile.getData();
    // 세그먼트 길이 필드는 2바이트이므로 한 세그먼트에 들어가는 프로필만 받는다
    int length = 2 + ICC_PROFILE_HEADER.length + 2 + data.length;
    if (length > 0xFFFF) {
      throw new IllegalArgumentException("ICC 프로필이 APP2 세그먼트 하나보다 큽니다");
    }
    ByteBuffer segment = ByteBuffer.allocate(2 + length);
    segment.put((byte) 0xFF).put((byte) 0xE2).putShort((short) length);
    segment.put(ICC_PROFILE_HEADER).put((byte) 1).put((byte) 1).put(data);
    return concat(
        Arrays.copyOfRange(jpeg, 0, 2), segment.array(), Arrays.copyOfRange(jpeg, 2, jpeg.length));
  }

  /** SOF0 헤더의 해상도만 바꾼다. 픽셀 데이터와 맞지 않으므로 디코딩 전에 거절돼야 하는 입력이다. */
  public static byte[] withDeclaredSize(byte[] jpeg, int width, int height) {
    byte[] patched = jpeg.clone();
    for (int i = 2; i + 9 < patched.length; i++) {
      if ((patched[i] & 0xFF) == 0xFF && (patched[i + 1] & 0xFF) == SOF0) {
        ByteBuffer.wrap(patched, i + 5, 4).putShort((short) height).putShort((short) width);
        return patched;
      }
    }
    throw new IllegalArgumentException("SOF0 마커가 없습니다");
  }

  /** EOI 뒤를 0으로 채워 정확히 지정한 크기로 만든다. 디코더는 EOI 뒤를 읽지 않는다. */
  public static byte[] paddedTo(byte[] jpeg, int size) {
    if (jpeg.length > size) {
      throw new IllegalArgumentException("원본이 목표 크기보다 큽니다");
    }
    return Arrays.copyOf(jpeg, size);
  }

  public static byte[] heic() {
    try (InputStream input =
        VisionTestPhotos.class.getResourceAsStream("/vision/photos/label.heic")) {
      return input.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public static BufferedImage read(byte[] jpeg) {
    try {
      return ImageIO.read(new ByteArrayInputStream(jpeg));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static byte[] concat(byte[]... parts) {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    for (byte[] part : parts) {
      output.writeBytes(part);
    }
    return output.toByteArray();
  }
}
