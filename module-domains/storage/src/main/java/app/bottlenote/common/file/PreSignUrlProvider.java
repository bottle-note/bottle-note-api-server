package app.bottlenote.common.file;

import static app.bottlenote.common.file.exception.FileExceptionCode.EXPIRY_TIME_RANGE_INVALID;
import static app.bottlenote.common.file.exception.FileExceptionCode.INVALID_UPLOAD_SIZE;

import app.bottlenote.common.file.exception.FileException;
import java.util.Calendar;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

public interface PreSignUrlProvider {

  Map<String, String> ALLOWED_CONTENT_TYPES = StorageObjectRules.ALLOWED_CONTENT_TYPES;

  String PATH_DELIMITER = StorageObjectRules.PATH_DELIMITER;
  String KEY_DELIMITER = "-";

  // 요청 한 번에 발급할 수 있는 최대 업로드 개수
  long MAX_UPLOAD_SIZE = 50;

  int MAX_ROOT_PATH_LENGTH = StorageObjectRules.MAX_ROOT_PATH_LENGTH;

  Pattern ROOT_PATH_PATTERN = StorageObjectRules.ROOT_PATH_PATTERN;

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
    String extension =
        StorageObjectRules.extensionOf(StorageObjectRules.normalizeContentType(contentType));
    String imageId = index + KEY_DELIMITER + UUID.randomUUID() + "." + extension;
    return StorageObjectRules.objectKey(StorageObjectRules.stripPathDelimiter(rootPath), imageId);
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
    StorageObjectRules.validateRootPath(rootPath);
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
}
