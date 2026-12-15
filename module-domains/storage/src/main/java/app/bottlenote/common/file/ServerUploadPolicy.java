package app.bottlenote.common.file;

import static app.bottlenote.common.file.exception.FileExceptionCode.EMPTY_UPLOAD_CONTENT;

import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.exception.FileException;
import java.util.UUID;

/**
 * 서버 업로드 요청의 검증과 key 생성 규칙. 운영 구현과 테스트 더블이 같은 규칙을 쓰도록 한 곳에 둔다.
 *
 * <p>경로·Content-Type·날짜 경로는 presigned URL 발급과 같은 {@link StorageObjectRules}를 쓴다.
 */
public final class ServerUploadPolicy {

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
