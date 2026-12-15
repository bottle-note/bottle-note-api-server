package app.bottlenote.vision.service.photo;

import static app.bottlenote.vision.constant.VisionFailureReason.DECODE_FAILED;
import static app.bottlenote.vision.constant.VisionFailureReason.RESOLUTION_EXCEEDED;

import io.github.valuya.heic.HeicDecodingOptions;
import io.github.valuya.heic.HeicFormatException;
import io.github.valuya.heic.HeicImage;
import io.github.valuya.heic.HeicImageTooLargeException;
import io.github.valuya.heic.PixelRegion;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** HEIC·HEIF는 컨테이너의 해상도를 먼저 확인하고 디코딩한다. 회전과 반전은 디코더가 반영한다. */
final class HeifPhotoDecoder {
  // 요청 스레드 하나가 CPU 코어를 모두 쓰지 않도록 병렬 디코딩을 끈다
  private static final HeicDecodingOptions OPTIONS =
      HeicDecodingOptions.DEFAULT.withMaxPixelCount(PhotoLimits.MAX_PIXELS).withParallel(false);

  private HeifPhotoDecoder() {}

  static DecodeResult decode(byte[] heif) {
    try {
      HeicImage photo = HeicImage.load(heif, OPTIONS);
      int width = photo.getWidth();
      int height = photo.getHeight();
      if (!PhotoLimits.withinResolution(width, height)) {
        return new DecodeResult.Refused(RESOLUTION_EXCEEDED);
      }
      BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
      int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
      photo.decodeArgb(PixelRegion.ofSize(width, height), pixels, 0, width);
      return new DecodeResult.Decoded(PhotoRenderer.render(image, ExifOrientation.NORMAL));
    } catch (HeicImageTooLargeException e) {
      return new DecodeResult.Refused(RESOLUTION_EXCEEDED);
    } catch (HeicFormatException e) {
      return new DecodeResult.Refused(DECODE_FAILED);
    }
  }
}
