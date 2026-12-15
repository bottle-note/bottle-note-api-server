package app.bottlenote.vision.exception;

import app.bottlenote.global.exception.custom.AbstractCustomException;

public class VisionException extends AbstractCustomException {
  public VisionException(VisionExceptionCode code) {
    super(code);
  }
}
