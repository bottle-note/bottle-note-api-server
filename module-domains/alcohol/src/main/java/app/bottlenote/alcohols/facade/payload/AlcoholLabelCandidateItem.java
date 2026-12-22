package app.bottlenote.alcohols.facade.payload;

/**
 * 라벨 후보 주류 요약. 숙성 연수와 캐스크는 저장된 문자열 그대로 담는다.
 *
 * @param age 숙성 연수 원문. 없을 수 있다
 * @param cask 캐스크 원문. 없을 수 있다
 */
public record AlcoholLabelCandidateItem(
    Long alcoholId, String korName, String engName, String age, String cask, String imageUrl) {
  public AlcoholLabelCandidateItem(
      Long alcoholId, String korName, String engName, String age, String cask) {
    this(alcoholId, korName, engName, age, cask, null);
  }
}
