package app.bottlenote.vision.client;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.Resource;

/** vision이 소유한 프롬프트 파일을 읽는다. */
final class Prompts {

  private Prompts() {}

  static String read(Resource resource) {
    try {
      return resource.getContentAsString(StandardCharsets.UTF_8).strip();
    } catch (IOException e) {
      throw new UncheckedIOException("프롬프트를 읽을 수 없습니다: " + resource, e);
    }
  }
}
