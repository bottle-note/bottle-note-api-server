package app.bottlenote.common.file;

/**
 * 서버 업로드({@link ServerFileUploader})로 올린 객체를 지우는 좁은 공개 계약. 리소스 로그를 쓰지 않으므로 기록과 삭제 시점은 호출 측이 정한다.
 *
 * <p>저장해 둔 key 문자열은 {@link ServerObjectKey#restore(String, String)}에 호출 측 업무 경로와 함께 넘겨 되살린 뒤 전달한다.
 * 그래서 presigned URL로 올린 객체와 다른 업무 경로의 객체는 지울 수 없다. 없는 객체를 지워도 성공으로 본다.
 */
public interface ServerFileDeleter {

  /**
   * @throws app.bottlenote.common.file.exception.FileException 저장소 삭제에 실패했을 때
   */
  void delete(ServerObjectKey key);
}
