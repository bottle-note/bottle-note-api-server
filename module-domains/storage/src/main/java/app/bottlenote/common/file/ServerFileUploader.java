package app.bottlenote.common.file;

import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.dto.response.ServerUploadItem;

/**
 * 서버가 이미 가진 바이트를 저장소에 올리는 좁은 공개 계약. 클라이언트가 직접 올리는 presigned URL 발급과 달리 서버가 검증·가공한 파일만 저장할 때 쓴다.
 *
 * <p>업로드 경로와 허용 Content-Type은 presigned URL 발급과 같은 규칙을 따른다. key는 presigned 발급과 겹치지 않는 {@link
 * ServerObjectKey} 형식으로 만든다. 리소스 로그는 남기지 않으며 저장한 파일의 기록은 호출 측이 소유한다.
 */
public interface ServerFileUploader {

  /**
   * @throws app.bottlenote.common.file.exception.FileException 경로·Content-Type·내용이 올바르지 않거나 업로드에
   *     실패했을 때
   */
  ServerUploadItem upload(ServerUploadRequest request);
}
