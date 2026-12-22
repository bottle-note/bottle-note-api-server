package app.bottlenote.vision.product.repository;

import static app.bottlenote.alcohols.domain.QAlcohol.alcohol;

import app.bottlenote.vision.product.dto.response.UserVisionAnalysisResponse.VisionAlcohol;
import com.querydsl.core.types.Projections;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class VisionAlcoholQueryRepository {
  private final JPAQueryFactory queryFactory;

  public Map<Long, VisionAlcohol> findByIds(List<Long> ids) {
    if (ids.isEmpty()) return Map.of();
    return queryFactory
        .select(
            Projections.constructor(
                VisionAlcohol.class,
                alcohol.id,
                alcohol.korName,
                alcohol.engName,
                alcohol.imageUrl,
                alcohol.age))
        .from(alcohol)
        .where(alcohol.id.in(ids), alcohol.deletedAt.isNull())
        .fetch()
        .stream()
        .collect(Collectors.toMap(VisionAlcohol::alcoholId, Function.identity()));
  }
}
