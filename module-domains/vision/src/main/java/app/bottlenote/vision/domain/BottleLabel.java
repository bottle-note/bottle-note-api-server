package app.bottlenote.vision.domain;

/**
 * 라벨 판독 결과. 필드 이름은 판독 프롬프트와 출력 스키마가 쓰는 이름과 같다.
 *
 * <p>캐스크·에디션·빈티지는 이전 형식의 판독에 없을 수 있어 비어 있어도 된다. 나머지 필드가 빠진 값은 만들 수 없다.
 *
 * @param bottle 사진에서 주류 병을 확인했는지
 * @param labelLegible 검색 근거가 되는 글자를 읽었는지
 */
public record BottleLabel(
    Boolean bottle,
    Boolean labelLegible,
    String englishName,
    String koreanName,
    String visibleText,
    String caskText,
    String editionText,
    String vintageText) {

  public BottleLabel {
    // 빠진 불리언을 false로 채우면 병 아님으로 잘못 끝나므로 값을 만들지 않는다
    if (bottle == null
        || labelLegible == null
        || englishName == null
        || koreanName == null
        || visibleText == null) {
      throw new IllegalArgumentException("라벨 판독의 필수 필드가 비어 있습니다");
    }
  }
}
