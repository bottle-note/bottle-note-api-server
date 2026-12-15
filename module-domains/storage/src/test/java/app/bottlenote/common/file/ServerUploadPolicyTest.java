package app.bottlenote.common.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.common.file.ServerUploadPolicy.ValidatedUpload;
import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.exception.FileException;
import app.bottlenote.common.file.exception.FileExceptionCode;
import app.bottlenote.common.file.fixture.FakeServerFileUploader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@DisplayName("[unit] 서버 업로드 검증 규칙")
class ServerUploadPolicyTest {
  private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

  @Test
  @DisplayName("경로의 앞뒤 구분자를 지우고 Content-Type을 소문자로 정규화해 확장자를 정한다")
  void 요청을_정규화할_수_있다() {
    ValidatedUpload upload =
        ServerUploadPolicy.validate(
            new ServerUploadRequest(JPEG, " Image/JPEG; charset=binary", "/vision/analysis/"));

    assertThat(upload.rootPath()).isEqualTo("vision/analysis");
    assertThat(upload.contentType()).isEqualTo("image/jpeg");
    assertThat(upload.extension()).isEqualTo("jpg");
    assertThat(upload.newKey()).matches("vision/analysis/\\d{8}/[0-9a-f-]{36}\\.jpg");
  }

  @ParameterizedTest(name = "contentType={0}, rootPath={1} -> {2}")
  @CsvSource({
    "image/heic, vision, UNSUPPORTED_CONTENT_TYPE",
    "'', vision, UNSUPPORTED_CONTENT_TYPE",
    "image/jpeg, ../vision, INVALID_ROOT_PATH",
    "image/jpeg, '  ', INVALID_ROOT_PATH",
    "image/jpeg, vision//analysis, INVALID_ROOT_PATH"
  })
  @DisplayName("운영 구현과 Fake 모두 같은 규칙으로 잘못된 Content-Type과 경로를 거부한다")
  void 잘못된_요청을_같은_규칙으로_거부한다(String contentType, String rootPath, FileExceptionCode expected) {
    ServerUploadRequest request = new ServerUploadRequest(JPEG, contentType, rootPath);

    assertCode(() -> ServerUploadPolicy.validate(request), expected);
    assertCode(() -> new FakeServerFileUploader().upload(request), expected);
  }

  @Test
  @DisplayName("내용이 비어 있으면 EMPTY_UPLOAD_CONTENT 예외를 던진다")
  void 빈_내용을_거부한다() {
    ServerUploadRequest request = new ServerUploadRequest(new byte[0], "image/jpeg", "vision");

    assertCode(() -> ServerUploadPolicy.validate(request), FileExceptionCode.EMPTY_UPLOAD_CONTENT);
    assertCode(
        () -> new FakeServerFileUploader().upload(request), FileExceptionCode.EMPTY_UPLOAD_CONTENT);
  }

  @Test
  @DisplayName("Fake는 검증을 통과한 바이트를 정규화한 Content-Type과 함께 보관한다")
  void Fake는_올린_내용을_보관한다() {
    FakeServerFileUploader fake = new FakeServerFileUploader();

    var item = fake.upload(new ServerUploadRequest(JPEG, "IMAGE/JPEG", "/vision/"));

    assertThat(item.key()).startsWith("vision/").endsWith(".jpg");
    assertThat(item.viewUrl()).isEqualTo(FakeServerFileUploader.VIEW_URL_PREFIX + item.key());
    assertThat(fake.find(item.key()))
        .hasValueSatisfying(
            stored -> {
              assertThat(stored.content()).isEqualTo(JPEG);
              assertThat(stored.contentType()).isEqualTo("image/jpeg");
            });
  }

  @Test
  @DisplayName("업로드가 만든 key는 삭제 key 검증을 통과한다")
  void 업로드가_만든_key를_삭제_key로_인정한다() {
    String key =
        ServerUploadPolicy.validate(new ServerUploadRequest(JPEG, "image/jpeg", "vision/analysis"))
            .newKey();

    assertThat(ServerUploadPolicy.validateObjectKey(key)).isEqualTo(key);
  }

  @ParameterizedTest(name = "key={0}")
  @CsvSource({
    "''",
    "vision/20261215",
    "vision/20261215/not-a-uuid.jpg",
    "vision/2026121/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg",
    "vision/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.heic",
    "/vision/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg",
    "../vision/20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg",
    "vision//20261215/0b9a2c4e-1d2f-4a6b-8c3d-5e7f9a1b2c3d.jpg"
  })
  @DisplayName("서버 업로드 형식이 아닌 key는 운영 규칙과 Fake 모두 INVALID_OBJECT_KEY로 거부한다")
  void 형식이_다른_key의_삭제를_거부한다(String key) {
    assertCode(
        () -> ServerUploadPolicy.validateObjectKey(key), FileExceptionCode.INVALID_OBJECT_KEY);
    assertCode(
        () -> new FakeServerFileUploader().delete(key), FileExceptionCode.INVALID_OBJECT_KEY);
  }

  @Test
  @DisplayName("Fake는 지운 key의 바이트를 더 이상 보관하지 않고 주입한 삭제 실패를 던진다")
  void Fake는_올린_객체를_지운다() {
    FakeServerFileUploader fake = new FakeServerFileUploader();
    String kept = fake.upload(new ServerUploadRequest(JPEG, "image/jpeg", "vision")).key();
    String removed = fake.upload(new ServerUploadRequest(JPEG, "image/jpeg", "vision")).key();

    fake.delete(removed);
    fake.failDeleteWith(FileExceptionCode.DELETE_FAILED);

    assertThat(fake.find(removed)).isEmpty();
    assertCode(() -> fake.delete(kept), FileExceptionCode.DELETE_FAILED);
    assertThat(fake.find(kept)).isPresent();
  }

  private static void assertCode(
      org.assertj.core.api.ThrowableAssert.ThrowingCallable call, FileExceptionCode code) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            FileException.class, e -> assertThat(e.getExceptionCode()).isEqualTo(code));
  }
}
