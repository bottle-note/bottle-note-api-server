package app.bottlenote.common.file.fixture;

import app.bottlenote.common.file.ServerFileDeleter;
import app.bottlenote.common.file.ServerFileUploader;
import app.bottlenote.common.file.ServerObjectKey;
import app.bottlenote.common.file.ServerUploadPolicy;
import app.bottlenote.common.file.ServerUploadPolicy.ValidatedUpload;
import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.dto.response.ServerUploadItem;
import app.bottlenote.common.file.exception.FileException;
import app.bottlenote.common.file.exception.FileExceptionCode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * ServerFileUploader와 ServerFileDeleter의 테스트 더블. 운영 구현과 같은 {@link ServerUploadPolicy}로 요청을 검증하고
 * {@link ServerObjectKey}로 key를 만들며, 올린 바이트를 key별로 메모리에 보관한다. 업로드 실패는 {@link
 * #failWith(FileExceptionCode)}, 삭제 실패는 {@link #failDeleteWith(FileExceptionCode)}로 주입한다.
 */
public class FakeServerFileUploader implements ServerFileUploader, ServerFileDeleter {
  public static final String VIEW_URL_PREFIX = "https://cdn.example.com/";

  private final Map<String, Stored> stored = new LinkedHashMap<>();
  private FileExceptionCode failure;
  private FileExceptionCode deleteFailure;

  @Override
  public ServerUploadItem upload(ServerUploadRequest request) {
    ValidatedUpload upload = ServerUploadPolicy.validate(request);
    if (failure != null) {
      throw new FileException(failure);
    }
    ServerObjectKey key = upload.newKey();
    stored.put(key.value(), new Stored(request.content(), upload.contentType()));
    return new ServerUploadItem(key, VIEW_URL_PREFIX + key.value());
  }

  @Override
  public void delete(ServerObjectKey key) {
    if (deleteFailure != null) {
      throw new FileException(deleteFailure);
    }
    stored.remove(key.value());
  }

  /** 다음 삭제 호출부터 지정한 코드의 FileException을 던진다. null이면 해제한다. */
  public void failDeleteWith(FileExceptionCode code) {
    this.deleteFailure = code;
  }

  /** 검증을 통과한 다음 호출부터 지정한 코드의 FileException을 던진다. null이면 해제한다. */
  public void failWith(FileExceptionCode code) {
    this.failure = code;
  }

  public Optional<Stored> find(String key) {
    return Optional.ofNullable(stored.get(key));
  }

  public int count() {
    return stored.size();
  }

  public void clear() {
    stored.clear();
    failure = null;
    deleteFailure = null;
  }

  public record Stored(byte[] content, String contentType) {}
}
