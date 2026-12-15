package app.bottlenote.vision.service.photo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** 회전 반영과 축소를 한 번에 그리고, 메타데이터 없이 JPEG로 인코딩한다. */
final class PhotoRenderer {

  private PhotoRenderer() {}

  /** 회전 방향을 반영하고 긴 변이 출력 한도를 넘지 않게 줄인 RGB 이미지. 투명한 부분은 흰색으로 채운다. */
  static BufferedImage render(BufferedImage source, int orientation) {
    int orientedWidth =
        ExifOrientation.swapsAxes(orientation) ? source.getHeight() : source.getWidth();
    int orientedHeight =
        ExifOrientation.swapsAxes(orientation) ? source.getWidth() : source.getHeight();
    double scale =
        Math.min(
            1.0, (double) PhotoLimits.OUTPUT_MAX_EDGE / Math.max(orientedWidth, orientedHeight));
    int width = Math.max(1, (int) Math.round(orientedWidth * scale));
    int height = Math.max(1, (int) Math.round(orientedHeight * scale));

    BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = target.createGraphics();
    try {
      graphics.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      graphics.setColor(Color.WHITE);
      graphics.fillRect(0, 0, width, height);
      graphics.scale((double) width / orientedWidth, (double) height / orientedHeight);
      graphics.transform(
          ExifOrientation.transform(orientation, source.getWidth(), source.getHeight()));
      graphics.drawImage(source, 0, 0, null);
    } finally {
      graphics.dispose();
    }
    return target;
  }

  /** 메타데이터 없이 품질 0.9로 인코딩한다. */
  static byte[] encodeJpeg(BufferedImage image) {
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
      writer.setOutput(output);
      ImageWriteParam params = writer.getDefaultWriteParam();
      params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      params.setCompressionQuality(PhotoLimits.OUTPUT_QUALITY);
      writer.write(null, new IIOImage(image, null, null), params);
      output.flush();
    } catch (IOException e) {
      // 메모리 버퍼에 쓰므로 입출력 오류는 실행 환경 문제다
      throw new UncheckedIOException("JPEG로 인코딩할 수 없습니다", e);
    } finally {
      writer.dispose();
    }
    return bytes.toByteArray();
  }
}
