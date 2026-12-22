package app.bottlenote.alcohols.repository;

import static app.bottlenote.alcohols.domain.QAlcohol.alcohol;

import app.bottlenote.alcohols.domain.AlcoholLabelCandidateRepository;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.common.annotation.JpaRepositoryImpl;
import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.Projections;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.List;
import lombok.RequiredArgsConstructor;

/**
 * vision 파일럿의 이름 부분 일치 조회를 옮긴 구현. 검색어마다 LOCATE로 영문명·한글명을 확인하므로 alcohols를 전체 스캔한다.
 *
 * <p>숙성 연수 조건은 표시명에만 연수가 있는 행을 놓치지 않도록 연수가 비었거나 숫자가 아닌 행도 남긴다.
 */
@JpaRepositoryImpl
@RequiredArgsConstructor
public class QueryDslAlcoholLabelCandidateRepository implements AlcoholLabelCandidateRepository {
  private static final String AGE_NUMBER_PATTERN = "^(0?[1-9]|[1-9][0-9])$";

  private final JPAQueryFactory queryFactory;

  @Override
  public List<AlcoholLabelCandidateItem> findLabelCandidates(List<String> terms, Integer ageYears) {
    if (terms == null || terms.isEmpty()) {
      return List.of();
    }
    BooleanBuilder where = new BooleanBuilder(alcohol.deletedAt.isNull()).and(nameMatches(terms));
    if (ageYears != null) {
      where.and(ageMatches(ageYears));
    }
    return queryFactory
        .select(
            Projections.constructor(
                AlcoholLabelCandidateItem.class,
                alcohol.id,
                alcohol.korName,
                alcohol.engName,
                alcohol.age,
                alcohol.cask,
                alcohol.imageUrl))
        .from(alcohol)
        .where(where)
        .orderBy(alcohol.id.asc())
        .fetch();
  }

  private BooleanBuilder nameMatches(List<String> terms) {
    BooleanBuilder any = new BooleanBuilder();
    for (String term : terms) {
      any.or(alcohol.engName.locate(term).gt(0).or(alcohol.korName.locate(term).gt(0)));
    }
    return any;
  }

  private BooleanExpression ageMatches(int ageYears) {
    String age = Integer.toString(ageYears);
    String padded = age.length() == 1 ? "0" + age : age;
    return alcohol
        .age
        .trim()
        .in(age, padded)
        .or(alcohol.age.isNull())
        .or(
            Expressions.booleanTemplate(
                "function('regexp_like', trim({0}), {1}) = false",
                alcohol.age, AGE_NUMBER_PATTERN));
  }
}
