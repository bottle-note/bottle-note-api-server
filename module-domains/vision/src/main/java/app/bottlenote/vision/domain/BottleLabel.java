package app.bottlenote.vision.domain;

/**
 * 라벨 판독 결과. 필드 이름은 판독 프롬프트와 출력 스키마가 쓰는 이름과 같다.
 *
 * @param bottle 사진에서 주류 병을 확인했는지
 * @param labelLegible 검색 근거가 되는 글자를 읽었는지
 */
public record BottleLabel(
    boolean bottle,
    boolean labelLegible,
    String englishName,
    String koreanName,
    String visibleText,
    String caskText,
    String editionText,
    String vintageText) {}
