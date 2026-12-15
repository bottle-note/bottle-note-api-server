package app.bottlenote.alcohols.facade.payload;

import java.util.List;

/**
 * 라벨 후보 조회 조건.
 *
 * @param terms 검색어 목록. 1개 이상 8개 이하이며 빈 검색어는 허용하지 않는다
 * @param ageYears 숙성 연수. 없으면 연수로 거르지 않는다
 */
public record AlcoholLabelCandidateQuery(List<String> terms, Integer ageYears) {
  public static final int MIN_TERMS = 1;
  public static final int MAX_TERMS = 8;

  public AlcoholLabelCandidateQuery {
    if (terms == null || terms.size() < MIN_TERMS || terms.size() > MAX_TERMS) {
      throw new IllegalArgumentException(
          "검색어는 %d개 이상 %d개 이하여야 합니다".formatted(MIN_TERMS, MAX_TERMS));
    }
    if (terms.stream().anyMatch(term -> term == null || term.isBlank())) {
      throw new IllegalArgumentException("빈 검색어는 허용하지 않습니다");
    }
    if (ageYears != null && ageYears < 1) {
      throw new IllegalArgumentException("숙성 연수는 1 이상이어야 합니다");
    }
    terms = List.copyOf(terms);
  }

  public static AlcoholLabelCandidateQuery of(List<String> terms) {
    return new AlcoholLabelCandidateQuery(terms, null);
  }
}
