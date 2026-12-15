package app.bottlenote.common.file.dto.request;

/**
 * 서버 업로드 요청.
 *
 * @param content 저장할 바이트
 * @param contentType 저장할 파일의 Content-Type. 확장자를 이 값으로 정한다
 * @param rootPath 업무 경로. 실제 key는 server/{rootPath}/{yyyyMMdd}/{uuid}.{확장자}다
 */
public record ServerUploadRequest(byte[] content, String contentType, String rootPath) {

  public ServerUploadRequest {
    content = content == null ? null : content.clone();
  }

  @Override
  public byte[] content() {
    return content == null ? null : content.clone();
  }

  public int size() {
    return content == null ? 0 : content.length;
  }

  // 로그에 바이트가 그대로 찍히지 않도록 크기만 남긴다
  @Override
  public String toString() {
    return "ServerUploadRequest[contentType=%s, rootPath=%s, bytes=%d]"
        .formatted(contentType, rootPath, size());
  }
}
