package app.bottlenote.vision.service.photo;

import static app.bottlenote.vision.constant.VisionFailureReason.DECODE_FAILED;
import static app.bottlenote.vision.constant.VisionFailureReason.RESOLUTION_EXCEEDED;

import java.awt.color.CMMException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** JPEG는 헤더의 해상도를 먼저 확인하고, 디코딩한 뒤 EXIF 회전 방향을 픽셀에 반영한다. */
final class JpegPhotoDecoder {

  private JpegPhotoDecoder() {}

  static DecodeResult decode(byte[] jpeg) {
    ImageReader reader = ImageIO.getImageReadersByFormatName("jpeg").next();
    // ImageIO 기본 설정은 디스크 캐시를 허용해 원본과 EXIF가 임시 파일을 거칠 수 있다
    try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg))) {
      reader.setInput(input, true, true);
      if (!PhotoLimits.withinResolution(reader.getWidth(0), reader.getHeight(0))) {
        return new DecodeResult.Refused(RESOLUTION_EXCEEDED);
      }
      BufferedImage pixels;
      try {
        pixels = reader.read(0);
      } catch (IllegalArgumentException | CMMException e) {
        // ICC 프로필이 픽셀 채널과 맞지 않으면 ImageIO는 색 변환 중에 IOException이 아닌 런타임 예외를 던진다
        return new DecodeResult.Refused(DECODE_FAILED);
      }
      return new DecodeResult.Decoded(PhotoRenderer.render(pixels, ExifOrientation.read(jpeg)));
    } catch (IOException e) {
      return new DecodeResult.Refused(DECODE_FAILED);
    } finally {
      reader.dispose();
    }
  }
}
