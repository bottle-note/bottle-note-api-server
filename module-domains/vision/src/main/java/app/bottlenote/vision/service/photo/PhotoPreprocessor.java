package app.bottlenote.vision.service.photo;

import static app.bottlenote.vision.constant.VisionFailureReason.FILE_TOO_LARGE;
import static app.bottlenote.vision.constant.VisionFailureReason.UNSUPPORTED_FORMAT;

import app.bottlenote.vision.constant.PhotoFormat;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.domain.PreprocessResult;
import app.bottlenote.vision.service.Sha256;
import java.awt.image.BufferedImage;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 모델 호출 전에 사진을 검증하고 메타데이터 없는 JPEG로 다시 인코딩한다.
 *
 * <p>형식 서명, 업로드 크기, 디코딩 전 해상도, 디코딩 순서로 확인한다. JPEG 입력도 다시 인코딩한다.
 */
@Component
public class PhotoPreprocessor {

  public PreprocessResult preprocess(byte[] upload) {
    Optional<PhotoFormat> format = PhotoFormat.detect(upload);
    if (format.isEmpty()) {
      return new PreprocessResult.Rejected(UNSUPPORTED_FORMAT);
    }
    if (!PhotoLimits.withinUploadSize(upload.length)) {
      return new PreprocessResult.Rejected(FILE_TOO_LARGE);
    }
    DecodeResult decoded =
        switch (format.get()) {
          case JPEG -> JpegPhotoDecoder.decode(upload);
          case HEIF -> HeifPhotoDecoder.decode(upload);
        };
    return switch (decoded) {
      case DecodeResult.Refused refused -> new PreprocessResult.Rejected(refused.reason());
      case DecodeResult.Decoded success -> accept(upload, success.image());
    };
  }

  private static PreprocessResult accept(byte[] upload, BufferedImage image) {
    return new PreprocessResult.Accepted(
        new NormalizedPhoto(
            Sha256.hex(upload),
            PhotoRenderer.encodeJpeg(image),
            image.getWidth(),
            image.getHeight()));
  }
}
