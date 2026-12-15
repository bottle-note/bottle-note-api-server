package app.external.http;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.regex.Pattern;

/**
 * 공급자 오류 응답을 로그와 실패 결과에 남겨도 되는 요약으로 줄인다.
 *
 * <p>오류 본문에는 인증 키 일부나 요청에 담은 data URL이 되돌아올 수 있으므로 원문과 메시지는 쓰지 않는다. 식별자 형식의 오류 코드만 남긴다.
 */
public final class ProviderErrorSummary {
  private static final Pattern ERROR_CODE = Pattern.compile("^[a-z][a-z0-9_.-]{0,63}$");

  private ProviderErrorSummary() {}

  public static String of(int status, String body, ObjectMapper objectMapper) {
    String code = errorCode(body, objectMapper);
    return code == null ? "HTTP " + status : "HTTP " + status + " (" + code + ")";
  }

  // OpenAI는 error.code, 다른 공급자는 error.type이나 code에 오류 종류를 담는다
  private static String errorCode(String body, ObjectMapper objectMapper) {
    if (body == null || body.isBlank()) {
      return null;
    }
    try {
      JsonNode root = objectMapper.readTree(body);
      if (root == null) {
        return null;
      }
      JsonNode error = root.path("error");
      for (JsonNode candidate :
          new JsonNode[] {error.path("code"), error.path("type"), root.path("code")}) {
        if (candidate.isTextual() && ERROR_CODE.matcher(candidate.asText()).matches()) {
          return candidate.asText();
        }
      }
    } catch (JacksonException e) {
      return null;
    }
    return null;
  }
}
