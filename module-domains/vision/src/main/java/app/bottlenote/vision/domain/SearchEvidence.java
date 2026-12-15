package app.bottlenote.vision.domain;

import java.util.List;

/**
 * 제품을 구분하는 식별 단서.
 *
 * @param conflicting 같은 종류의 식별자가 라벨에 서로 다르게 적혀 있는지
 */
public record SearchEvidence(
    List<String> editionTerms,
    String batchNumber,
    String caskNumber,
    boolean conflicting,
    List<String> caskTerms,
    List<String> releaseTerms,
    Integer vintageYear) {

  public SearchEvidence {
    caskTerms = caskTerms == null ? List.of() : List.copyOf(caskTerms);
    releaseTerms = releaseTerms == null ? List.of() : List.copyOf(releaseTerms);
  }
}
