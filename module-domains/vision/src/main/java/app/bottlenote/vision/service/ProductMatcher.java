package app.bottlenote.vision.service;

import app.bottlenote.vision.domain.CandidateAlcohol;
import app.bottlenote.vision.domain.LabelSearch;
import app.bottlenote.vision.domain.ProductMatch;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 후보 주류의 순위를 매기고 자동 확정 여부를 정한다. 파일럿의 규칙을 그대로 옮겼다. */
final class ProductMatcher {
  private static final int MAX_RESULTS = 5;
  private static final int IDENTIFIER_SCORE = 9;
  private static final int LABEL_QUALIFIER_SCORE = 12;
  private static final Set<String> CASK_WORDS = Set.of("cask", "wood", "finish");

  private ProductMatcher() {}

  static ProductMatch rank(LabelSearch search, List<CandidateAlcohol> products) {
    var evidence = search.evidence();
    var name = search.nameTerms() == null ? Set.<String>of() : Set.copyOf(search.nameTerms());
    boolean named = name.stream().anyMatch(LabelEvidence::identityWord);
    var identified = new HashSet<>(name);
    if (evidence != null) {
      identified.addAll(evidence.caskTerms());
      identified.addAll(evidence.releaseTerms());
    }
    var label = new HashSet<>(named ? name : search.normalizedTerms());
    label.addAll(identified);
    var edition = evidence == null ? List.<String>of() : evidence.editionTerms();
    label.addAll(edition);
    var visible = Set.copyOf(search.normalizedTerms());
    boolean canConfirm =
        named && evidence != null && !evidence.conflicting() && identified.containsAll(edition);
    var ranked =
        products.stream()
            .map(product -> score(search, name, identified, label, visible, canConfirm, product))
            .filter(Objects::nonNull)
            .sorted(
                Comparator.comparingInt(Match::ageTier)
                    .reversed()
                    .thenComparing(Comparator.comparingInt(Match::score).reversed())
                    .thenComparingLong(match -> match.product().alcoholId()))
            .limit(MAX_RESULTS)
            .toList();
    if (ranked.isEmpty()) return new ProductMatch(false, List.of());

    var best = ranked.getFirst();
    var choices =
        best.ageCompatible() ? ranked.stream().filter(Match::ageCompatible).toList() : ranked;
    // 라벨의 연수와 같은 술은 연수 표기가 없는 형제 제품과 점수를 겨루지 않는다
    var rivals = choices.stream().filter(match -> match.ageTier() == best.ageTier()).toList();
    boolean automatic =
        best.complete() && (rivals.size() == 1 || rivals.get(1).score() < best.score());
    return new ProductMatch(
        automatic, (automatic ? List.of(best) : choices).stream().map(Match::product).toList());
  }

  private static Match score(
      LabelSearch search,
      Set<String> name,
      Set<String> identified,
      Set<String> label,
      Set<String> visible,
      boolean canConfirm,
      CandidateAlcohol product) {
    var english = LabelEvidence.tokens(product.engName());
    var korean = LabelEvidence.tokens(product.korName());
    int englishScore = nameScore(label, visible, english);
    int koreanScore = nameScore(label, visible, korean);
    int nameScore = Math.max(englishScore, koreanScore);
    if (nameScore <= 0) return null;

    var source = search.evidence();
    var target =
        LabelEvidence.catalogIdentifiers(product.engName(), product.korName(), product.age());
    String batch = source == null ? null : source.batchNumber();
    String cask = source == null ? null : source.caskNumber();
    if (conflict(batch, target.batchNumber()) || conflict(cask, target.caskNumber())) return null;

    var candidateWords = new HashSet<>(english);
    candidateWords.addAll(korean);
    Integer vintage = source == null ? null : source.vintageYear();
    boolean sameVintage = vintage != null && vintage.equals(target.vintageYear());
    boolean sameRelease =
        source != null
            && !source.releaseTerms().isEmpty()
            && candidateWords.containsAll(source.releaseTerms());
    boolean sameCask =
        source != null && matchesCask(source.caskTerms(), candidateWords, product.cask());
    if (sameVintage) candidateWords.add(vintage.toString());
    if (sameCask) candidateWords.addAll(source.caskTerms());

    int ageTier = ageTier(search.ageYears(), target.ageYears());
    boolean fullName =
        (englishScore > 0 && identified.containsAll(english))
            || (koreanScore > 0 && identified.containsAll(korean));
    boolean complete =
        canConfirm
            && fullName
            && !target.conflicting()
            && coversName(candidateWords, name)
            && Objects.equals(search.ageYears(), target.ageYears())
            && Objects.equals(batch, target.batchNumber())
            && Objects.equals(cask, target.caskNumber())
            && Objects.equals(vintage, target.vintageYear())
            && (source.caskTerms().isEmpty() || sameCask)
            && (source.releaseTerms().isEmpty() || sameRelease);
    int score =
        nameScore
            + identifierScore(search.ageYears(), target.ageYears())
            + identifierScore(batch, target.batchNumber())
            + identifierScore(cask, target.caskNumber())
            + identifierScore(vintage, target.vintageYear())
            + (sameCask ? LABEL_QUALIFIER_SCORE : 0)
            + (sameRelease ? LABEL_QUALIFIER_SCORE : 0);
    return new Match(product, score, complete, ageTier);
  }

  // 판독한 이름의 단어가 모두 후보 이름에 있어야 한다. 판독 모델이 덧붙인 지역명은 후보 이름에 없으면 근거로 보지 않고,
  // 모델이 옮겨 적은 한글 단어는 표기가 조금 달라도 같은 단어로 본다
  private static boolean coversName(Set<String> candidateWords, Set<String> name) {
    return name.stream()
        .allMatch(
            word ->
                candidateWords.contains(word)
                    || LabelEvidence.regionWord(word)
                    || candidateWords.stream()
                        .anyMatch(candidate -> LabelEvidence.similarHangulWord(word, candidate)));
  }

  /** 라벨 연수와 같으면 2, 어느 한쪽 연수를 모르면 1, 서로 다르면 0. */
  private static int ageTier(Integer label, Integer catalog) {
    if (label == null || catalog == null) return 1;
    return label.equals(catalog) ? 2 : 0;
  }

  private static boolean matchesCask(
      List<String> labelCask, Set<String> title, String catalogCask) {
    var qualifiers = labelCask.stream().filter(word -> !CASK_WORDS.contains(word)).toList();
    if (qualifiers.isEmpty()) return false;
    if (title.containsAll(qualifiers)) return true;
    var words = new HashSet<>(title);
    words.addAll(LabelEvidence.tokens(catalogCask));
    return words.containsAll(qualifiers);
  }

  private static int nameScore(Set<String> label, Set<String> visible, Set<String> name) {
    if (name.stream().filter(LabelEvidence::identityWord).noneMatch(label::contains)) return 0;
    long matched = name.stream().filter(label::contains).count();
    if (matched < name.size()
        && name.stream()
            .allMatch(
                word ->
                    label.contains(word)
                        || (visible.contains(word)
                            && word.codePoints().anyMatch(Character::isLetter)))) {
      return name.size() * 12;
    }
    return (int) (matched * 12 - (name.size() - matched) * 3);
  }

  private static boolean conflict(Object label, Object catalog) {
    return label != null && catalog != null && !label.equals(catalog);
  }

  private static int identifierScore(Object label, Object catalog) {
    return label != null && label.equals(catalog) ? IDENTIFIER_SCORE : 0;
  }

  private record Match(CandidateAlcohol product, int score, boolean complete, int ageTier) {
    boolean ageCompatible() {
      return ageTier > 0;
    }
  }
}
