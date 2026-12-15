package app.bottlenote.vision.domain;

import java.util.List;

/**
 * 페이지 조회 결과. 도메인 저장소 포트가 Spring Data 타입을 노출하지 않도록 쓰는 자체 타입이다.
 *
 * @param page 0부터 시작하는 페이지 번호
 */
public record VisionPage<T>(List<T> content, int page, int size, long totalElements) {

  public VisionPage {
    content = List.copyOf(content);
  }

  public <R> VisionPage<R> map(java.util.function.Function<T, R> mapper) {
    return new VisionPage<>(content.stream().map(mapper).toList(), page, size, totalElements);
  }
}
