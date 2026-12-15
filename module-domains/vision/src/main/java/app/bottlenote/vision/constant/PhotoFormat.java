package app.bottlenote.vision.constant;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

/** 파일 내용의 서명으로 판별한 사진 형식. 확장자와 Content-Type은 쓰지 않는다. */
public enum PhotoFormat {
  JPEG,
  HEIF;

  private static final int FTYP_OFFSET = 4;
  private static final int BRAND_OFFSET = 8;
  private static final Set<String> HEIF_BRANDS =
      Set.of("heic", "heix", "hevc", "hevx", "heim", "heis", "hevm", "hevs", "mif1", "msf1");

  public static Optional<PhotoFormat> detect(byte[] content) {
    if (content.length >= 3
        && content[0] == (byte) 0xFF
        && content[1] == (byte) 0xD8
        && content[2] == (byte) 0xFF) {
      return Optional.of(JPEG);
    }
    if (content.length >= BRAND_OFFSET + 4
        && "ftyp".equals(ascii(content, FTYP_OFFSET))
        && HEIF_BRANDS.contains(ascii(content, BRAND_OFFSET))) {
      return Optional.of(HEIF);
    }
    return Optional.empty();
  }

  private static String ascii(byte[] content, int offset) {
    return new String(Arrays.copyOfRange(content, offset, offset + 4), StandardCharsets.US_ASCII);
  }
}
