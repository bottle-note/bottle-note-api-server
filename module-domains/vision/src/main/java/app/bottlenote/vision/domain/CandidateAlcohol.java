package app.bottlenote.vision.domain;

import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;

/** 점수화 대상 주류. 숙성 연수와 캐스크는 카탈로그 원문이다. */
public record CandidateAlcohol(
    long alcoholId, String engName, String korName, String age, String cask) {

  public static CandidateAlcohol from(AlcoholLabelCandidateItem item) {
    return new CandidateAlcohol(
        item.alcoholId(), item.engName(), item.korName(), item.age(), item.cask());
  }
}
