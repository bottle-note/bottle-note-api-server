package app.bottlenote.vision.service.photo;

import static app.bottlenote.vision.constant.VisionFailureReason.DECODE_FAILED;
import static app.bottlenote.vision.constant.VisionFailureReason.RESOLUTION_EXCEEDED;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** JPEG는 헤더의 해상도를 먼저 확인하고, 디코딩한 뒤 EXIF 회전 방향을 픽셀에 반영한다. */
final class JpegPhotoDecoder {

  private JpegPhotoDecoder() {}

  static DecodeResult decode(byte[] jpeg) {
    ImageReader reader = ImageIO.getImageReadersByFormatName("jpeg").next();
    try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(jpeg))) {
      reader.setInput(input, true, true);
      if (!PhotoLimits.withinResolution(reader.getWidth(0), reader.getHeight(0))) {
        return new DecodeResult.Refused(RESOLUTION_EXCEEDED);
      }
      return new DecodeResult.Decoded(
          PhotoRenderer.render(reader.read(0), ExifOrientation.read(jpeg)));
    } catch (IOException e) {
      return new DecodeResult.Refused(DECODE_FAILED);
    } finally {
      reader.dispose();
    }
  }
}
