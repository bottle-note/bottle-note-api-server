package app.bottlenote.common.file;

/**
 * 서버 업로드({@link ServerFileUploader})로 올린 객체를 key로 지우는 좁은 공개 계약. 리소스 로그를 쓰지 않으므로 기록과 삭제 시점은 호출 측이
 * 정한다.
 *
 * <p>key는 서버 업로드가 만든 {rootPath}/{yyyyMMdd}/{uuid}.{확장자} 형식만 받는다. 없는 객체를 지워도 성공으로 본다.
 */
public interface ServerFileDeleter {

  /**
   * @throws app.bottlenote.common.file.exception.FileException key 형식이 올바르지 않거나 삭제에 실패했을 때
   */
  void delete(String key);
}
