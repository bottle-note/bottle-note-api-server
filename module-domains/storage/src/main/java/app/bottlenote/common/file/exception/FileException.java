package app.bottlenote.common.file.exception;

import app.bottlenote.global.exception.custom.AbstractCustomException;
import lombok.Getter;

@Getter
public class FileException extends AbstractCustomException {
  public FileException(FileExceptionCode code) {
    super(code);
  }

  // 저장소 SDK 예외처럼 원인을 추적해야 하는 실패에 쓴다
  public FileException(FileExceptionCode code, Throwable cause) {
    super(code);
    initCause(cause);
  }
}
