package app.bottlenote.vision.domain;

import java.util.List;

/**
 * 라벨에서 뽑은 검색 단서.
 *
 * @param query 판독 문구의 앞부분. 기록용이다
 * @param normalizedTerms 판독 문구 전체에서 뽑은 낱말
 * @param queryTerms 후보 조회에 쓰는 검색어. 최대 8개다
 * @param nameTerms 제품명에서 뽑은 낱말
 * @param ageYears 숙성 연수. 읽지 못했거나 서로 다르면 비어 있다
 */
public record LabelSearch(
    String query,
    List<String> normalizedTerms,
    List<String> queryTerms,
    List<String> nameTerms,
    Integer ageYears,
    SearchEvidence evidence) {}
