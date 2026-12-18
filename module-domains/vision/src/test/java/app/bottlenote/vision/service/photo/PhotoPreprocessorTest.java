package app.bottlenote.vision.service.photo;

import static app.bottlenote.vision.fixture.VisionTestPhotos.heic;
import static app.bottlenote.vision.fixture.VisionTestPhotos.jpeg;
import static app.bottlenote.vision.fixture.VisionTestPhotos.paddedTo;
import static app.bottlenote.vision.fixture.VisionTestPhotos.read;
import static app.bottlenote.vision.fixture.VisionTestPhotos.withDeclaredSize;
import static app.bottlenote.vision.fixture.VisionTestPhotos.withExif;
import static app.bottlenote.vision.fixture.VisionTestPhotos.withIccProfile;
import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.domain.PreprocessResult;
import app.bottlenote.vision.service.Sha256;
import java.awt.Color;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

@Tag("unit")
@DisplayName("[unit] [service] 사진 전처리")
class PhotoPreprocessorTest {
  private final PhotoPreprocessor preprocessor = new PhotoPreprocessor();

  @Nested
  @DisplayName("통과")
  class Accepted {

    @Test
    @DisplayName("JPEG도 다시 인코딩하고 지문은 업로드 원본 바이트의 SHA-256이다")
    void JPEG를_다시_인코딩할_수_있다() {
      byte[] upload = jpeg(400, 200);

      NormalizedPhoto photo = accept(upload);

      assertThat(photo.fingerprint()).isEqualTo(Sha256.hex(upload));
      assertThat(photo.jpeg()).isNotEqualTo(upload);
      assertThat(photo.width()).isEqualTo(400);
      assertThat(photo.height()).isEqualTo(200);
      assertThat(read(photo.jpeg()).getWidth()).isEqualTo(400);
    }

    @Test
    @DisplayName("긴 변이 1,800px를 넘으면 비율을 유지해 1,800px로 줄인다")
    void 긴_변을_출력_한도로_줄인다() {
      NormalizedPhoto photo = accept(jpeg(3600, 1800));

      assertThat(photo.width()).isEqualTo(1800);
      assertThat(photo.height()).isEqualTo(900);
    }

    @Test
    @DisplayName("HEIC를 디코딩해 긴 변 1,800px의 JPEG로 바꾼다")
    void HEIC를_JPEG로_바꿀_수_있다() {
      NormalizedPhoto photo = accept(heic());

      BufferedImage image = read(photo.jpeg());
      assertThat(image.getWidth()).isEqualTo(1800);
      assertThat(image.getHeight()).isEqualTo(900);
    }

    @Test
    @DisplayName("EXIF가 든 JPEG는 회전 방향을 픽셀에 반영하고 출력에 EXIF를 남기지 않는다")
    void EXIF_회전을_반영하고_메타데이터를_지운다() {
      // 왼쪽 위가 빨간 400x200 사진을 시계 방향 90도로 보이게 하는 방향(6)
      byte[] upload = withExif(jpeg(400, 200), 6, "SecretCamera");

      NormalizedPhoto photo = accept(upload);

      assertThat(photo.width()).isEqualTo(200);
      assertThat(photo.height()).isEqualTo(400);
      BufferedImage image = read(photo.jpeg());
      assertThat(isRed(image.getRGB(150, 50))).as("오른쪽 위").isTrue();
      assertThat(isRed(image.getRGB(50, 50))).as("왼쪽 위").isFalse();
      assertThat(contains(photo.jpeg(), "Exif")).isFalse();
      assertThat(contains(photo.jpeg(), "SecretCamera")).isFalse();
      assertThat(contains(upload, "SecretCamera")).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("app.bottlenote.vision.service.photo.PhotoPreprocessorTest#corruptedExif")
    @DisplayName("EXIF가 손상됐으면 예외 없이 기본 방향으로 다시 인코딩한다")
    void 손상된_EXIF는_기본_방향을_쓴다(String description, byte[] app1Payload) {
      NormalizedPhoto photo = accept(withApp1(jpeg(400, 200), app1Payload));

      assertThat(photo.width()).isEqualTo(400);
      assertThat(photo.height()).isEqualTo(200);
      assertThat(isRed(read(photo.jpeg()).getRGB(50, 50))).as("왼쪽 위").isTrue();
    }

    @Test
    @DisplayName("ImageIO의 디스크 캐시 디렉터리에 쓸 수 없어도 JPEG를 메모리에서 디코딩한다")
    void 디스크_캐시_없이_JPEG를_디코딩한다() throws IOException {
      byte[] upload = jpeg(400, 200);
      Path cacheDirectory = Files.createTempDirectory("vision-imageio-cache");
      File previousDirectory = ImageIO.getCacheDirectory();
      boolean previousUseCache = ImageIO.getUseCache();
      try {
        ImageIO.setUseCache(true);
        ImageIO.setCacheDirectory(cacheDirectory.toFile());
        assertThat(cacheDirectory.toFile().setWritable(false)).isTrue();

        accept(upload);

        try (Stream<Path> files = Files.list(cacheDirectory)) {
          assertThat(files).isEmpty();
        }
      } finally {
        cacheDirectory.toFile().setWritable(true);
        ImageIO.setCacheDirectory(previousDirectory);
        ImageIO.setUseCache(previousUseCache);
        Files.deleteIfExists(cacheDirectory);
      }
    }

    @Test
    @DisplayName("업로드 크기가 정확히 4MB이면 받는다")
    void 크기_경계값을_받는다() {
      assertThat(preprocessor.preprocess(paddedTo(jpeg(40, 40), PhotoLimits.MAX_UPLOAD_BYTES)))
          .isInstanceOf(PreprocessResult.Accepted.class);
    }

    @Test
    @DisplayName("긴 변이 정확히 10,000px이면 디코딩해 받는다")
    void 긴_변_경계값을_받는다() {
      NormalizedPhoto photo = accept(jpeg(10_000, 8));

      assertThat(photo.width()).isEqualTo(1800);
    }
  }

  @Nested
  @DisplayName("거절")
  class Rejected {

    @Test
    @DisplayName("JPEG·HEIC 서명이 아니면 확장자와 무관하게 형식 불일치로 거절한다")
    void 서명이_다르면_형식_불일치로_거절한다() {
      byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

      assertRejected(png, VisionFailureReason.UNSUPPORTED_FORMAT);
      assertRejected(new byte[0], VisionFailureReason.UNSUPPORTED_FORMAT);
    }

    @Test
    @DisplayName("업로드 크기가 4MB보다 1바이트 크면 크기 초과로 거절한다")
    void 크기를_넘으면_거절한다() {
      assertRejected(
          paddedTo(jpeg(40, 40), PhotoLimits.MAX_UPLOAD_BYTES + 1),
          VisionFailureReason.FILE_TOO_LARGE);
    }

    @Test
    @DisplayName("헤더의 긴 변이 10,001px이면 디코딩하지 않고 해상도 초과로 거절한다")
    void 긴_변을_넘으면_디코딩_전에_거절한다() {
      // 픽셀 데이터는 40x40이므로 디코딩했다면 디코딩 실패가 나온다
      assertRejected(
          withDeclaredSize(jpeg(40, 40), 10_001, 1), VisionFailureReason.RESOLUTION_EXCEEDED);
    }

    @Test
    @DisplayName("헤더의 전체 픽셀이 5,000만을 넘으면 디코딩하지 않고 해상도 초과로 거절한다")
    void 전체_픽셀을_넘으면_디코딩_전에_거절한다() {
      assertRejected(
          withDeclaredSize(jpeg(40, 40), 5_101, 9_802), VisionFailureReason.RESOLUTION_EXCEEDED);
    }

    @Test
    @DisplayName("서명은 맞지만 내용을 디코딩할 수 없으면 디코딩 실패로 거절한다")
    void 깨진_사진은_디코딩_실패로_거절한다() {
      byte[] brokenJpeg = Arrays.copyOf(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}, 64);
      byte[] brokenHeic = Arrays.copyOf(heic(), 64);

      assertRejected(brokenJpeg, VisionFailureReason.DECODE_FAILED);
      assertRejected(brokenHeic, VisionFailureReason.DECODE_FAILED);
    }

    @Test
    @DisplayName("3채널 JPEG에 회색조 ICC 프로필이 들어 있을 때 디코딩 실패로 거절한다")
    void 채널_수와_다른_색_프로필은_디코딩_실패로_거절한다() {
      // 헤더는 읽히고 픽셀을 색 변환할 때 ImageIO가 IllegalArgumentException을 던지는 입력이다
      byte[] upload = withIccProfile(jpeg(40, 40), ICC_Profile.getInstance(ColorSpace.CS_GRAY));

      assertRejected(upload, VisionFailureReason.DECODE_FAILED);
    }
  }

  @ParameterizedTest(name = "{0}x{1} -> {2}")
  @CsvSource({
    "10000, 5000, true",
    "5000, 10000, true",
    "10001, 1, false",
    "1, 10001, false",
    "5101, 9802, false",
    "0, 100, false"
  })
  @DisplayName("해상도 한도는 긴 변 10,000px 이하이면서 전체 5,000만 픽셀 이하다")
  void 해상도_한도의_경계를_판정한다(int width, int height, boolean expected) {
    assertThat(PhotoLimits.withinResolution(width, height)).isEqualTo(expected);
  }

  static Stream<Arguments> corruptedExif() {
    byte[] exif = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);
    return Stream.of(
        Arguments.of("표식보다 짧은 APP1", "Exi".getBytes(StandardCharsets.US_ASCII)),
        Arguments.of("TIFF 헤더가 없는 APP1", exif),
        Arguments.of(
            "버퍼를 넘는 IFD 오프셋",
            concat(
                exif, new byte[] {'M', 'M', 0, 42, 0x7F, (byte) 0xFF, (byte) 0xFF, (byte) 0xF0})),
        Arguments.of(
            "부호 없는 범위의 IFD 오프셋",
            concat(
                exif,
                new byte[] {'M', 'M', 0, 42, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFE})),
        Arguments.of(
            "버퍼를 넘는 항목 수",
            concat(exif, new byte[] {'M', 'M', 0, 42, 0, 0, 0, 8, (byte) 0xFF, (byte) 0xFF})));
  }

  /** SOI 바로 뒤에 주어진 내용의 APP1 세그먼트를 넣는다. */
  private static byte[] withApp1(byte[] jpeg, byte[] payload) {
    byte[] segment = new byte[4 + payload.length];
    segment[0] = (byte) 0xFF;
    segment[1] = (byte) 0xE1;
    segment[2] = (byte) ((payload.length + 2) >> 8);
    segment[3] = (byte) (payload.length + 2);
    System.arraycopy(payload, 0, segment, 4, payload.length);
    return concat(
        Arrays.copyOfRange(jpeg, 0, 2), segment, Arrays.copyOfRange(jpeg, 2, jpeg.length));
  }

  private static byte[] concat(byte[]... parts) {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    for (byte[] part : parts) {
      output.writeBytes(part);
    }
    return output.toByteArray();
  }

  private NormalizedPhoto accept(byte[] upload) {
    PreprocessResult result = preprocessor.preprocess(upload);
    assertThat(result).isInstanceOf(PreprocessResult.Accepted.class);
    return ((PreprocessResult.Accepted) result).photo();
  }

  private void assertRejected(byte[] upload, VisionFailureReason reason) {
    assertThat(preprocessor.preprocess(upload)).isEqualTo(new PreprocessResult.Rejected(reason));
  }

  private static boolean isRed(int rgb) {
    Color color = new Color(rgb);
    return color.getRed() > 200 && color.getBlue() < 60;
  }

  private static boolean contains(byte[] content, String text) {
    return new String(content, StandardCharsets.ISO_8859_1).contains(text);
  }
}
