package app.bottlenote.alcohols.repository;

import app.bottlenote.alcohols.domain.AlcoholLabelCatalogSource;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import app.bottlenote.common.annotation.JpaRepositoryImpl;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;

@JpaRepositoryImpl
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JpaAlcoholLabelCatalogSource implements AlcoholLabelCatalogSource {
  private static final String COLUMNS =
      " id, kor_name, eng_name, age, cask, image_url from alcohols where deleted_at is null";
  private static final String AGE =
      " and (trim(age) in (:age, :padded) or age is null or not regexp_like(trim(age), '^(0?[1-9]|[1-9][0-9])$'))";
  private final EntityManager entityManager;

  @Override
  public Data load(int limit) {
    // 같은 collation에서도 DB 엔진에 따라 LOCATE의 종성과 악센트 처리가 다르다.
    var probe =
        (Object[])
            entityManager
                .createNativeQuery("select locate('라가', '핀라간'), locate('e', 'É')")
                .getSingleResult();
    return new Data(
        ((Number) probe[0]).intValue() > 0,
        ((Number) probe[1]).intValue() > 0,
        rows(
            entityManager
                .createNativeQuery(
                    "select /*+ MAX_EXECUTION_TIME(2000) */" + COLUMNS + " order by id")
                .setMaxResults(limit)));
  }

  @Override
  public List<AlcoholLabelCandidateItem> find(AlcoholLabelSearchInfo query) {
    var terms = query.terms();
    String names =
        IntStream.range(0, terms.size())
            .mapToObj(
                i -> "(locate(:t%1$d, eng_name)>0 or locate(:t%1$d, kor_name)>0)".formatted(i))
            .collect(Collectors.joining(" or ", " and (", ")"));
    String sql =
        "select /*+ MAX_EXECUTION_TIME(200) */"
            + COLUMNS
            + names
            + (query.ageYears() == null ? "" : AGE)
            + " order by id";
    Query bound = entityManager.createNativeQuery(sql);
    for (int i = 0; i < terms.size(); i++) bound.setParameter("t" + i, terms.get(i));
    if (query.ageYears() != null) {
      String age = query.ageYears().toString();
      bound.setParameter("age", age);
      bound.setParameter("padded", age.length() == 1 ? "0" + age : age);
    }
    return rows(bound);
  }

  private static List<AlcoholLabelCandidateItem> rows(Query query) {
    List<AlcoholLabelCandidateItem> rows = new ArrayList<>();
    for (Object result : query.getResultList()) {
      var row = (Object[]) result;
      rows.add(
          new AlcoholLabelCandidateItem(
              ((Number) row[0]).longValue(),
              (String) row[1],
              (String) row[2],
              (String) row[3],
              (String) row[4],
              (String) row[5]));
    }
    return rows;
  }
}
