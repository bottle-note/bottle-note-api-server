package app.bottlenote.common.file;

import static app.bottlenote.common.file.exception.FileExceptionCode.EXPIRY_TIME_RANGE_INVALID;
import static app.bottlenote.common.file.exception.FileExceptionCode.INVALID_ROOT_PATH;
import static app.bottlenote.common.file.exception.FileExceptionCode.INVALID_UPLOAD_SIZE;
import static app.bottlenote.common.file.exception.FileExceptionCode.UNSUPPORTED_CONTENT_TYPE;
import static java.time.format.DateTimeFormatter.ofPattern;

import app.bottlenote.common.file.exception.FileException;
import java.time.LocalDate;
import java.util.Calendar;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

public interface PreSignUrlProvider {

  Map<String, String> ALLOWED_CONTENT_TYPES =
      Map.of(
          "image/jpeg", "jpg",
          "image/png", "png",
          "image/webp", "webp",
          "image/gif", "gif",
          "image/svg+xml", "svg",
          "video/mp4", "mp4",
          "application/pdf", "pdf");

  String PATH_DELIMITER = "/";
  String KEY_DELIMITER = "-";

  // 요청 한 번에 발급할 수 있는 최대 업로드 개수
  long MAX_UPLOAD_SIZE = 50;

  // 앞뒤 구분자를 포함한 rootPath의 최대 길이
  int MAX_ROOT_PATH_LENGTH = 100;

  // 앞뒤 구분자를 제거한 rootPath 형식 (영문·숫자·_·- 세그먼트를 /로 연결)
  Pattern ROOT_PATH_PATTERN = Pattern.compile("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*");

  /**
   * PreSignUrl을 생성한다.
   *
   * @param imageKey the image key
   * @param contentType 업로드할 파일의 Content-Type
   * @return the string
   */
  String generatePreSignUrl(String imageKey, String contentType);

  /**
   * ViewUrl을 생성한다. cloud front url 에 s3 key를 조합해 반환한다. 실제 오브젝트를 조회하기 위해 사용된다.
   *
   * @param cloudFrontUrl 배포 클라우드 프론트 URL
   * @param imageKey s3 오브젝트 루트 경로
   * @return the string
   */
  String generateViewUrl(String cloudFrontUrl, String imageKey);

  /**
   * 루트 경로를 포함한 오브젝트 키를 생성한다. contentType에 따라 확장자를 결정한다.
   *
   * @param rootPath 저장할 루트 경로
   * @param index 업로드 순번
   * @param contentType 업로드할 파일의 Content-Type
   * @return 생성된 오브젝트 키
   */
  default String getImageKey(String rootPath, Long index, String contentType) {
    rootPath = stripPathDelimiter(rootPath);

    String normalized = contentType.strip().toLowerCase();
    int semicolon = normalized.indexOf(';');
    if (semicolon > 0) {
      normalized = normalized.substring(0, semicolon).strip();
    }
    String extension = ALLOWED_CONTENT_TYPES.get(normalized);
    if (extension == null) {
      throw new FileException(UNSUPPORTED_CONTENT_TYPE);
    }

    String uploadAt = LocalDate.now().format(ofPattern("yyyyMMdd"));
    String imageId = index + KEY_DELIMITER + UUID.randomUUID() + "." + extension;

    return rootPath + PATH_DELIMITER + uploadAt + PATH_DELIMITER + imageId;
  }

  /**
   * presigned URL 발급 전에 업로드 경로와 개수를 검증한다.
   *
   * @param rootPath 저장할 루트 경로
   * @param uploadSize 업로드할 개수
   */
  default void validateUploadRequest(String rootPath, Long uploadSize) {
    if (uploadSize == null || uploadSize < 1 || uploadSize > MAX_UPLOAD_SIZE) {
      throw new FileException(INVALID_UPLOAD_SIZE);
    }
    if (rootPath == null || rootPath.isBlank() || rootPath.length() > MAX_ROOT_PATH_LENGTH) {
      throw new FileException(INVALID_ROOT_PATH);
    }
    if (!ROOT_PATH_PATTERN.matcher(stripPathDelimiter(rootPath)).matches()) {
      throw new FileException(INVALID_ROOT_PATH);
    }
  }

  /**
   * 업로드 가능 만료 시간을 계산하여 반환한다.
   *
   * @param minutes 만료 시간 (분)
   * @return 만료 시간 객체(Calendar)
   */
  default Calendar getUploadExpiryTime(Integer minutes) {
    if (Objects.isNull(minutes)) minutes = 5;

    if (minutes < 1 || minutes > 10) {
      throw new FileException(EXPIRY_TIME_RANGE_INVALID);
    }

    Calendar expiryTime = Calendar.getInstance();
    expiryTime.add(Calendar.MINUTE, minutes);
    return expiryTime;
  }

  private String stripPathDelimiter(String rootPath) {
    if (rootPath.startsWith(PATH_DELIMITER)) {
      rootPath = rootPath.substring(1);
    }
    if (rootPath.endsWith(PATH_DELIMITER)) {
      rootPath = rootPath.substring(0, rootPath.length() - 1);
    }
    return rootPath;
  }
}
