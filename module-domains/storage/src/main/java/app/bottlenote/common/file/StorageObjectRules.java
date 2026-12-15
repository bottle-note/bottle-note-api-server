package app.bottlenote.common.file;

import static app.bottlenote.common.file.exception.FileExceptionCode.INVALID_ROOT_PATH;
import static app.bottlenote.common.file.exception.FileExceptionCode.UNSUPPORTED_CONTENT_TYPE;

import app.bottlenote.common.file.exception.FileException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 저장소 객체의 공통 규칙. presigned URL 발급과 서버 업로드가 Content-Type, 업로드 경로, 날짜 경로, 조회 URL을 같은 방식으로 다루도록 한 곳에
 * 둔다.
 */
public final class StorageObjectRules {

  public static final Map<String, String> ALLOWED_CONTENT_TYPES =
      Map.of(
          "image/jpeg", "jpg",
          "image/png", "png",
          "image/webp", "webp",
          "image/gif", "gif",
          "image/svg+xml", "svg",
          "video/mp4", "mp4",
          "application/pdf", "pdf");

  public static final String PATH_DELIMITER = "/";

  // 앞뒤 구분자를 포함한 rootPath의 최대 길이
  public static final int MAX_ROOT_PATH_LENGTH = 100;

  // 앞뒤 구분자를 제거한 rootPath 형식 (영문·숫자·_·- 세그먼트를 /로 연결)
  public static final Pattern ROOT_PATH_PATTERN =
      Pattern.compile("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*");

  private static final DateTimeFormatter DATE_PATH = DateTimeFormatter.ofPattern("yyyyMMdd");

  private StorageObjectRules() {}

  /**
   * Content-Type을 소문자로 바꾸고 파라미터를 지운다.
   *
   * <p>presigned URL 발급의 기존 동작을 유지하려고 기본 locale로 소문자화한다.
   *
   * @throws FileException 허용하지 않는 Content-Type일 때
   */
  public static String normalizeContentType(String contentType) {
    if (contentType == null) {
      throw new FileException(UNSUPPORTED_CONTENT_TYPE);
    }
    String normalized = contentType.strip().toLowerCase();
    int semicolon = normalized.indexOf(';');
    if (semicolon > 0) {
      normalized = normalized.substring(0, semicolon).strip();
    }
    if (!ALLOWED_CONTENT_TYPES.containsKey(normalized)) {
      throw new FileException(UNSUPPORTED_CONTENT_TYPE);
    }
    return normalized;
  }

  /** 정규화한 Content-Type의 확장자. */
  public static String extensionOf(String normalizedContentType) {
    return ALLOWED_CONTENT_TYPES.get(normalizedContentType);
  }

  /**
   * 업로드 경로를 검증하고 앞뒤 구분자를 지운 경로를 돌려준다.
   *
   * @throws FileException 비었거나 길거나 허용하지 않는 문자가 있을 때
   */
  public static String validateRootPath(String rootPath) {
    if (rootPath == null || rootPath.isBlank() || rootPath.length() > MAX_ROOT_PATH_LENGTH) {
      throw new FileException(INVALID_ROOT_PATH);
    }
    String stripped = stripPathDelimiter(rootPath);
    if (!ROOT_PATH_PATTERN.matcher(stripped).matches()) {
      throw new FileException(INVALID_ROOT_PATH);
    }
    return stripped;
  }

  /** 앞뒤 구분자를 하나씩 지운다. */
  public static String stripPathDelimiter(String rootPath) {
    String stripped = rootPath;
    if (stripped.startsWith(PATH_DELIMITER)) {
      stripped = stripped.substring(1);
    }
    if (stripped.endsWith(PATH_DELIMITER)) {
      stripped = stripped.substring(0, stripped.length() - 1);
    }
    return stripped;
  }

  /** {rootPath}/{yyyyMMdd}/{fileName} 형식의 객체 key를 만든다. rootPath는 구분자를 지운 값이어야 한다. */
  public static String objectKey(String rootPath, String fileName) {
    return rootPath
        + PATH_DELIMITER
        + LocalDate.now().format(DATE_PATH)
        + PATH_DELIMITER
        + fileName;
  }

  /** CloudFront 주소 끝의 구분자를 모두 지운다. */
  public static String normalizeBaseUrl(String url) {
    String normalized = url;
    while (normalized.endsWith(PATH_DELIMITER)) {
      normalized = normalized.substring(0, normalized.length() - 1);
    }
    return normalized;
  }

  /** CloudFront 주소와 객체 key로 조회 URL을 만든다. */
  public static String viewUrl(String cloudFrontUrl, String key) {
    return normalizeBaseUrl(cloudFrontUrl) + PATH_DELIMITER + key;
  }
}
