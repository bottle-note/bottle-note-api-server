package app.bottlenote.alcohols.fixture;

import app.bottlenote.alcohols.facade.AlcoholLabelCandidateFacade;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateQuery;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * AlcoholLabelCandidateFacade의 테스트 더블. 운영 구현과 같은 규칙(이름 부분 일치, 숙성 연수 조건)으로 등록한 후보를 거른다.
 *
 * <p>MySQL 기본 collation처럼 대소문자를 구분하지 않는다. 받은 조건은 {@link #queries()}로 확인한다.
 */
public class FakeAlcoholLabelCandidateFacade implements AlcoholLabelCandidateFacade {
  private static final Pattern AGE_NUMBER = Pattern.compile("^(0?[1-9]|[1-9][0-9])$");

  private final Map<Long, AlcoholLabelCandidateItem> alcohols = new LinkedHashMap<>();
  private final List<AlcoholLabelCandidateQuery> queries = new ArrayList<>();

  public void add(AlcoholLabelCandidateItem item) {
    alcohols.put(item.alcoholId(), item);
  }

  public List<AlcoholLabelCandidateQuery> queries() {
    return List.copyOf(queries);
  }

  public void clear() {
    alcohols.clear();
    queries.clear();
  }

  @Override
  public List<AlcoholLabelCandidateItem> findLabelCandidates(AlcoholLabelCandidateQuery query) {
    queries.add(query);
    return alcohols.values().stream()
        .filter(item -> matchesName(item, query.terms()))
        .filter(item -> query.ageYears() == null || matchesAge(item.age(), query.ageYears()))
        .toList();
  }

  private boolean matchesName(AlcoholLabelCandidateItem item, List<String> terms) {
    return terms.stream()
        .map(term -> term.toLowerCase(Locale.ROOT))
        .anyMatch(term -> contains(item.engName(), term) || contains(item.korName(), term));
  }

  private boolean contains(String name, String term) {
    return name != null && name.toLowerCase(Locale.ROOT).contains(term);
  }

  private boolean matchesAge(String age, int ageYears) {
    if (age == null) {
      return true;
    }
    String trimmed = age.strip();
    String expected = Integer.toString(ageYears);
    String padded = expected.length() == 1 ? "0" + expected : expected;
    return trimmed.equals(expected)
        || trimmed.equals(padded)
        || !AGE_NUMBER.matcher(trimmed).matches();
  }
}
