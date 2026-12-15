package app.bottlenote.vision.domain;

import java.util.List;

/**
 * 점수화 결과.
 *
 * @param automatic 첫 후보를 자동 확정했는지. 참이면 products는 한 개다
 * @param products 순위대로 나열한 후보. 최대 5개다
 */
public record ProductMatch(boolean automatic, List<CandidateAlcohol> products) {

  public ProductMatch {
    products = List.copyOf(products);
  }
}
