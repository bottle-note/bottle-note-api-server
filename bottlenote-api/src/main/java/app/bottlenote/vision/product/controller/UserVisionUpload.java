package app.bottlenote.vision.product.controller;

import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import java.io.IOException;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

final class UserVisionUpload {
  private UserVisionUpload() {}

  static byte[] readPhoto(MultipartFile photo, MultipartHttpServletRequest request)
      throws IOException {
    if (request.getMultiFileMap().values().stream().mapToInt(List::size).sum() != 1) {
      throw new VisionException(VisionExceptionCode.PHOTO_SINGLE_REQUIRED);
    }
    if (photo.isEmpty()) throw new VisionException(VisionExceptionCode.PHOTO_REQUIRED);
    return photo.getBytes();
  }
}
