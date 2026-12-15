package app.bottlenote.vision.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.common.file.ServerObjectKey;
import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.exception.FileExceptionCode;
import app.bottlenote.common.file.fixture.FakeServerFileUploader;
import app.bottlenote.vision.domain.NormalizedPhoto;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] [repository] 서버 업로드 기반 사진 저장소")
class ServerFileVisionPhotoStorageTest {
  private static final NormalizedPhoto PHOTO =
      new NormalizedPhoto(
          "a".repeat(64), new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1}, 1, 1);

  private final FakeServerFileUploader serverFiles = new FakeServerFileUploader();
  private final ServerFileVisionPhotoStorage storage =
      new ServerFileVisionPhotoStorage(serverFiles, serverFiles);

  @Test
  @DisplayName("사진을 JPEG로 분석 사진 경로에 올리고 객체 key를 돌려준다")
  void 사진을_저장할_수_있다() {
    String key = storage.store(PHOTO).orElseThrow();

    assertThat(key)
        .startsWith(
            ServerObjectKey.SERVER_PREFIX
                + "/"
                + ServerFileVisionPhotoStorage.PHOTO_ROOT_PATH
                + "/")
        .endsWith(".jpg");
    assertThat(serverFiles.find(key))
        .hasValueSatisfying(
            stored -> {
              assertThat(stored.content()).isEqualTo(PHOTO.jpeg());
              assertThat(stored.contentType()).isEqualTo("image/jpeg");
            });
  }

  @Test
  @DisplayName("분석 사진 경로의 서버 업로드 key가 아니면 다른 업무의 객체를 지우지 않고 거짓을 돌려준다")
  void 분석_사진이_아닌_key는_지우지_않는다() {
    String otherBusiness =
        serverFiles
            .upload(new ServerUploadRequest(PHOTO.jpeg(), "image/jpeg", "review/images"))
            .key()
            .value();

    assertThat(storage.delete(otherBusiness)).isFalse();
    assertThat(storage.delete("vision/analyses/1-presigned.jpg")).isFalse();
    assertThat(serverFiles.find(otherBusiness)).isPresent();
  }

  @Test
  @DisplayName("업로드에 실패하면 예외 대신 빈 값을 돌려준다")
  void 업로드_실패는_빈_값이다() {
    serverFiles.failWith(FileExceptionCode.UPLOAD_FAILED);

    assertThat(storage.store(PHOTO)).isEqualTo(Optional.empty());
  }

  @Test
  @DisplayName("올린 사진을 지우고, 지우지 못하면 거짓을 돌려준다")
  void 사진을_지울_수_있다() {
    String removed = storage.store(PHOTO).orElseThrow();
    String kept = storage.store(PHOTO).orElseThrow();

    boolean deleted = storage.delete(removed);
    serverFiles.failDeleteWith(FileExceptionCode.DELETE_FAILED);

    assertThat(deleted).isTrue();
    assertThat(serverFiles.find(removed)).isEmpty();
    assertThat(storage.delete(kept)).isFalse();
    assertThat(serverFiles.find(kept)).isPresent();
  }
}
