package app.external.imagereading.dto.response;

import java.util.Optional;

/** 이미지 판독 결과. 호출 측이 성공과 실패를 모두 명시적으로 처리하도록 sealed로 둔다. */
public sealed interface ImageReadingResult {

  /**
   * @param responseId 공급자 응답 ID
   * @param model 공급자가 실제로 응답한 모델
   * @param outputJson 스키마에 맞춰 생성된 JSON 원문. 업무 해석은 호출 측이 한다
   */
  record Success(String responseId, String model, ImageReadingUsage usage, String outputJson)
      implements ImageReadingResult {}

  /**
   * @param httpStatus 공급자 HTTP 상태. 응답을 받지 못했으면 비어 있다
   * @param responseId 응답을 받았다면 공급자 응답 ID
   * @param message 원인 설명. 요청 본문과 인증 정보는 담지 않는다
   */
  record Failure(
      ImageReadingFailureType type, Integer httpStatus, String responseId, String message)
      implements ImageReadingResult {

    public static Failure of(ImageReadingFailureType type, String message) {
      return new Failure(type, null, null, message);
    }

    public Optional<Integer> status() {
      return Optional.ofNullable(httpStatus);
    }

    public boolean retryable() {
      return type.isRetryable();
    }
  }
}
