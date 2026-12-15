package app.bottlenote.common.file;

import static app.bottlenote.common.file.exception.FileExceptionCode.EMPTY_UPLOAD_CONTENT;
import static app.bottlenote.common.file.exception.FileExceptionCode.INVALID_OBJECT_KEY;

import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.exception.FileException;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 서버 업로드 요청의 검증과 key 생성 규칙. 운영 구현과 테스트 더블이 같은 규칙을 쓰도록 한 곳에 둔다.
 *
 * <p>경로·Content-Type·날짜 경로는 presigned URL 발급과 같은 {@link StorageObjectRules}를 쓴다.
 */
public final class ServerUploadPolicy {

  // {rootPath}/{yyyyMMdd}/{uuid}.{확장자}. rootPath는 StorageObjectRules로 따로 검증한다
  private static final Pattern SERVER_OBJECT_KEY =
      Pattern.compile(
          "(?<rootPath>.+)/\\d{8}/[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.(?<extension>[a-z0-9]+)");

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
    String contentType = StorageObjectRules.normalizeContentType(request.contentType());
    return new ValidatedUpload(
        StorageObjectRules.validateRootPath(request.rootPath()),
        contentType,
        StorageObjectRules.extensionOf(contentType));
  }

  /**
   * 서버 업로드가 만든 형식의 객체 key인지 검증한다. 삭제 계약이 다른 경로의 객체를 지우지 않도록 업로드와 같은 경로·확장자 규칙을 쓴다.
   *
   * @throws FileException key 형식이 {@link ValidatedUpload#newKey()}가 만드는 형식과 다를 때
   */
  public static String validateObjectKey(String key) {
    Matcher matcher = SERVER_OBJECT_KEY.matcher(key == null ? "" : key);
    if (!matcher.matches()
        || !StorageObjectRules.ALLOWED_CONTENT_TYPES.containsValue(matcher.group("extension"))
        || !isNormalizedRootPath(matcher.group("rootPath"))) {
      throw new FileException(INVALID_OBJECT_KEY);
    }
    return key;
  }

  // 앞뒤 구분자가 있으면 정규화 결과와 달라지므로 key 안의 경로로 인정하지 않는다
  private static boolean isNormalizedRootPath(String rootPath) {
    try {
      return rootPath.equals(StorageObjectRules.validateRootPath(rootPath));
    } catch (FileException e) {
      return false;
    }
  }

  /**
   * @param rootPath 앞뒤 구분자를 제거한 경로
   * @param contentType 소문자로 정규화하고 파라미터를 제거한 Content-Type
   * @param extension Content-Type에 대응하는 확장자
   */
  public record ValidatedUpload(String rootPath, String contentType, String extension) {

    /** {rootPath}/{yyyyMMdd}/{uuid}.{확장자} 형식의 새 key를 만든다. */
    public String newKey() {
      return StorageObjectRules.objectKey(rootPath, UUID.randomUUID() + "." + extension);
    }
  }
}
