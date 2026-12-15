package app.bottlenote.common.file;

import static app.bottlenote.common.file.exception.FileExceptionCode.EMPTY_UPLOAD_CONTENT;
import static app.bottlenote.common.file.exception.FileExceptionCode.INVALID_ROOT_PATH;
import static app.bottlenote.common.file.exception.FileExceptionCode.UNSUPPORTED_CONTENT_TYPE;

import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.exception.FileException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/**
 * 서버 업로드 요청의 검증과 key 생성 규칙. 운영 구현과 테스트 더블이 같은 규칙을 쓰도록 한 곳에 둔다.
 *
 * <p>경로 형식과 허용 Content-Type은 presigned URL 발급({@link PreSignUrlProvider})과 같다.
 */
public final class ServerUploadPolicy {
  private static final String DELIMITER = PreSignUrlProvider.PATH_DELIMITER;
  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

  private ServerUploadPolicy() {}

  /**
   * 요청을 검증하고 정규화한 값을 돌려준다.
   *
   * @throws FileException 내용이 비었거나 Content-Type·경로가 규칙에 맞지 않을 때
   */
  public static ValidatedUpload validate(ServerUploadRequest request) {
    if (request == null || request.size() == 0) {
      throw new FileException(EMPTY_UPLOAD_CONTENT);
    }
    String contentType = normalizeContentType(request.contentType());
    return new ValidatedUpload(
        normalizeRootPath(request.rootPath()),
        contentType,
        PreSignUrlProvider.ALLOWED_CONTENT_TYPES.get(contentType));
  }

  private static String normalizeContentType(String contentType) {
    if (contentType == null) {
      throw new FileException(UNSUPPORTED_CONTENT_TYPE);
    }
    String normalized = contentType.strip().toLowerCase(Locale.ROOT);
    int semicolon = normalized.indexOf(';');
    if (semicolon > 0) {
      normalized = normalized.substring(0, semicolon).strip();
    }
    if (!PreSignUrlProvider.ALLOWED_CONTENT_TYPES.containsKey(normalized)) {
      throw new FileException(UNSUPPORTED_CONTENT_TYPE);
    }
    return normalized;
  }

  private static String normalizeRootPath(String rootPath) {
    if (rootPath == null
        || rootPath.isBlank()
        || rootPath.length() > PreSignUrlProvider.MAX_ROOT_PATH_LENGTH) {
      throw new FileException(INVALID_ROOT_PATH);
    }
    String stripped = rootPath;
    if (stripped.startsWith(DELIMITER)) {
      stripped = stripped.substring(1);
    }
    if (stripped.endsWith(DELIMITER)) {
      stripped = stripped.substring(0, stripped.length() - 1);
    }
    if (!PreSignUrlProvider.ROOT_PATH_PATTERN.matcher(stripped).matches()) {
      throw new FileException(INVALID_ROOT_PATH);
    }
    return stripped;
  }

  /**
   * @param rootPath 앞뒤 구분자를 제거한 경로
   * @param contentType 소문자로 정규화하고 파라미터를 제거한 Content-Type
   * @param extension Content-Type에 대응하는 확장자
   */
  public record ValidatedUpload(String rootPath, String contentType, String extension) {

    /** {rootPath}/{yyyyMMdd}/{uuid}.{확장자} 형식의 새 key를 만든다. */
    public String newKey() {
      return rootPath
          + DELIMITER
          + LocalDate.now().format(DATE)
          + DELIMITER
          + UUID.randomUUID()
          + "."
          + extension;
    }
  }
}
