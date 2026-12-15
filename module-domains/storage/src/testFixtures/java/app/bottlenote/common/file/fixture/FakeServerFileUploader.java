package app.bottlenote.common.file.fixture;

import app.bottlenote.common.file.ServerFileUploader;
import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.dto.response.ServerUploadItem;
import app.bottlenote.common.file.exception.FileException;
import app.bottlenote.common.file.exception.FileExceptionCode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/** ServerFileUploader의 테스트 더블. 올린 바이트를 key별로 메모리에 보관하고 실패를 주입할 수 있다. */
public class FakeServerFileUploader implements ServerFileUploader {
  public static final String VIEW_URL_PREFIX = "https://cdn.example.com/";

  private final Map<String, Stored> stored = new LinkedHashMap<>();
  private final AtomicLong sequence = new AtomicLong();
  private FileExceptionCode failure;

  @Override
  public ServerUploadItem upload(ServerUploadRequest request) {
    if (failure != null) {
      throw new FileException(failure);
    }
    if (request == null || request.size() == 0) {
      throw new FileException(FileExceptionCode.EMPTY_UPLOAD_CONTENT);
    }
    String key = strip(request.rootPath()) + "/fake-" + sequence.incrementAndGet();
    stored.put(key, new Stored(request.content(), request.contentType()));
    return new ServerUploadItem(key, VIEW_URL_PREFIX + key);
  }

  /** 다음 호출부터 지정한 코드의 FileException을 던진다. null이면 해제한다. */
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

  private static String strip(String rootPath) {
    if (rootPath == null) {
      return "";
    }
    return rootPath.replaceAll("^/+|/+$", "");
  }

  public record Stored(byte[] content, String contentType) {}
}
