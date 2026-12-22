package app.external.imagereading;

import app.external.imagereading.dto.request.ImageReadingRequest;
import app.external.imagereading.dto.response.ImageReadingResult;

/**
 * 이미지와 JSON 스키마를 받아 구조화된 JSON 결과를 돌려주는 판독 계약. 프롬프트와 스키마의 의미는 호출 측이 소유한다.
 *
 * <p>공급자 오류는 예외 대신 {@link ImageReadingResult.Failure}로 반환한다.
 */
public interface ImageReadingClient {

  default ImageReadingResult read(ImageReadingRequest request) {
    return read(request, () -> {});
  }

  /** 설정과 직렬화 검사를 통과한 뒤 HTTP 전송 직전에 beforeSend를 실행한다. */
  ImageReadingResult read(ImageReadingRequest request, Runnable beforeSend);

  /**
   * 호출하기 전에 알 수 있는 공급자와 설정 모델의 식별자. 같은 입력의 판독 결과를 재사용할 때 키로 쓴다. 공급자가 실제로 응답한 모델은 {@link
   * ImageReadingResult.Success#model()}에 담긴다.
   */
  String modelIdentifier();
}
