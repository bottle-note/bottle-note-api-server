package app.bottlenote.common.file.fixture;

import app.bottlenote.common.file.ServerFileUploader;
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
 * ServerFileUploader의 테스트 더블. 운영 구현과 같은 {@link ServerUploadPolicy}로 요청을 검증하고, 올린 바이트를 key별로 메모리에
 * 보관한다. 저장소 실패는 {@link #failWith(FileExceptionCode)}로 주입한다.
 */
public class FakeServerFileUploader implements ServerFileUploader {
  public static final String VIEW_URL_PREFIX = "https://cdn.example.com/";

  private final Map<String, Stored> stored = new LinkedHashMap<>();
  private FileExceptionCode failure;

  @Override
  public ServerUploadItem upload(ServerUploadRequest request) {
    ValidatedUpload upload = ServerUploadPolicy.validate(request);
    if (failure != null) {
      throw new FileException(failure);
    }
    String key = upload.newKey();
    stored.put(key, new Stored(request.content(), upload.contentType()));
    return new ServerUploadItem(key, VIEW_URL_PREFIX + key);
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
  }

  public record Stored(byte[] content, String contentType) {}
}
