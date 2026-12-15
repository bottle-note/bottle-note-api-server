package app.bottlenote.common.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.common.file.ServerUploadPolicy.ValidatedUpload;
import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.exception.FileException;
import app.bottlenote.common.file.exception.FileExceptionCode;
import app.bottlenote.common.file.service.ImageUploadService;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@DisplayName("[unit] 서버 업로드 객체 key")
class ServerObjectKeyTest {
  private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
  private static final String UUID = "0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d";

  // presigned 발급의 key 생성만 쓰므로 저장소 의존은 넣지 않는다
  private static final PreSignUrlProvider PRESIGNED =
      new ImageUploadService(null, null, "test-bucket", "https://cdn.example.com");

  @Test
  @DisplayName("업로드가 만든 key는 server 경로 아래에 두고 같은 업무 경로로 되살릴 수 있다")
  void 업로드가_만든_key를_되살릴_수_있다() {
    ServerObjectKey issued = issue("vision/analysis");

    ServerObjectKey restored = ServerObjectKey.restore("/vision/analysis/", issued.value());

    assertThat(issued.value()).matches("server/vision/analysis/\\d{8}/[0-9a-f-]{36}\\.jpg");
    assertThat(restored).isEqualTo(issued);
    assertThat(restored.rootPath()).isEqualTo("vision/analysis");
  }

  @ParameterizedTest(name = "rootPath={0}")
  @ValueSource(strings = {"vision", "server/vision"})
  @DisplayName("현행 presigned 발급 key는 업무 경로와 관계없이 INVALID_OBJECT_KEY로 거부한다")
  void 현행_presigned_key를_거부한다(String rootPath) {
    String presignedKey = PRESIGNED.getImageKey(rootPath, 1L, "image/jpeg");

    assertCode(
        () -> ServerObjectKey.restore(rootPath, presignedKey),
        FileExceptionCode.INVALID_OBJECT_KEY);
    assertCode(
        () -> ServerObjectKey.restore("vision", presignedKey),
        FileExceptionCode.INVALID_OBJECT_KEY);
  }

  @ParameterizedTest(name = "key={0}")
  @ValueSource(
      strings = {
        "1-images/20240601/" + UUID + ".jpg",
        "1-vision/20240601/" + UUID + ".jpg",
        "1-server/vision/20240601/" + UUID + ".jpg"
      })
  @DisplayName("순번을 앞에 붙인 구형 presigned key는 INVALID_OBJECT_KEY로 거부한다")
  void 구형_presigned_key를_거부한다(String key) {
    assertCode(() -> ServerObjectKey.restore("vision", key), FileExceptionCode.INVALID_OBJECT_KEY);
    assertCode(() -> ServerObjectKey.restore("images", key), FileExceptionCode.INVALID_OBJECT_KEY);
  }

  @ParameterizedTest(name = "issued={0}, expected={1}")
  @CsvSource({"review, vision", "vision/analysis, vision", "vision, vision/analysis"})
  @DisplayName("다른 업무 경로로 올린 서버 key는 OBJECT_KEY_ROOT_PATH_MISMATCH로 거부한다")
  void 다른_업무_경로의_key를_거부한다(String issuedRootPath, String expectedRootPath) {
    String key = issue(issuedRootPath).value();

    assertCode(
        () -> ServerObjectKey.restore(expectedRootPath, key),
        FileExceptionCode.OBJECT_KEY_ROOT_PATH_MISMATCH);
  }

  @ParameterizedTest(name = "key={0}")
  @CsvSource({
    "''",
    "server/vision/20261215",
    "server/vision/20261215/not-a-uuid.jpg",
    "server/vision/2026121/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg",
    "server/vision/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.heic",
    "server/vision/20261215/0B9A2C4E-1D2F-4A6B-8C3D-5E7F9A1B2C3D.jpg",
    "server//vision/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg",
    "server/../vision/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg",
    "/server/vision/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg",
    "vision/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg"
  })
  @DisplayName("형식이 깨진 key는 INVALID_OBJECT_KEY로 거부한다")
  void 형식이_깨진_key를_거부한다(String key) {
    assertCode(() -> ServerObjectKey.restore("vision", key), FileExceptionCode.INVALID_OBJECT_KEY);
  }

  @Test
  @DisplayName("key가 null이면 INVALID_OBJECT_KEY로 거부한다")
  void null_key를_거부한다() {
    assertCode(() -> ServerObjectKey.restore("vision", null), FileExceptionCode.INVALID_OBJECT_KEY);
  }

  @ParameterizedTest(name = "expectedRootPath={0}")
  @ValueSource(strings = {"", "../vision", "vision//analysis"})
  @DisplayName("호출 측 업무 경로가 올바르지 않으면 key를 보기 전에 INVALID_ROOT_PATH로 거부한다")
  void 잘못된_업무_경로를_거부한다(String expectedRootPath) {
    String key = issue("vision").value();

    assertCode(
        () -> ServerObjectKey.restore(expectedRootPath, key), FileExceptionCode.INVALID_ROOT_PATH);
  }

  @ParameterizedTest(name = "rootPath={0}, extension={1} -> {2}")
  @CsvSource({
    "../vision, jpg, INVALID_ROOT_PATH",
    "/vision/, jpg, INVALID_ROOT_PATH",
    "vision//analysis, jpg, INVALID_ROOT_PATH",
    ", jpg, INVALID_ROOT_PATH",
    "vision, heic, UNSUPPORTED_CONTENT_TYPE",
    "vision, jpg/../x, UNSUPPORTED_CONTENT_TYPE",
    "vision, , UNSUPPORTED_CONTENT_TYPE"
  })
  @DisplayName("검증을 거치지 않고 만든 ValidatedUpload로는 key를 발급하지 않고 발급 시점에 다시 거부한다")
  void 검증을_우회한_key_발급을_거부한다(String rootPath, String extension, FileExceptionCode expected) {
    ValidatedUpload bypassed = new ValidatedUpload(rootPath, "image/jpeg", extension);

    assertCode(bypassed::newKey, expected);
  }

  private static ServerObjectKey issue(String rootPath) {
    ValidatedUpload upload =
        ServerUploadPolicy.validate(new ServerUploadRequest(JPEG, "image/jpeg", rootPath));
    return upload.newKey();
  }

  private static void assertCode(ThrowingCallable call, FileExceptionCode code) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            FileException.class, e -> assertThat(e.getExceptionCode()).isEqualTo(code));
  }
}
