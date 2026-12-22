package app.bottlenote.vision.service;

import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.LabelSearch;
import app.bottlenote.vision.domain.SearchEvidence;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 라벨 판독 결과에서 검색어와 식별자(숙성 연수, 배치, 캐스크, 빈티지)를 뽑는다. 파일럿의 규칙을 그대로 옮겼다. */
public final class LabelEvidence {
  private static final Pattern AGE =
      Pattern.compile(
          "(?<![\\d.])(\\d{1,2})[\\s-]*(?:년(?:산)?|yo|years?(?:[\\s-]+old)?)(?![\\p{L}\\p{N}])");
  private static final Pattern BATCH =
      Pattern.compile(
          "(?<!\\p{L})(?:batch|배치)\\s*(?:no\\.?\\s*|#\\s*)?(\\d{1,6}[a-z]?)(?![\\p{L}\\p{N}])");
  private static final Pattern CASK =
      Pattern.compile(
          "(?<!\\p{L})(?:cask|캐스크)\\s*(?:no\\.?\\s*|#\\s*)?(\\d{1,6}[a-z]?)(?![\\p{L}\\p{N}])");
  private static final String YEAR = "(?:18|19|20)\\d{2}";
  private static final Pattern VINTAGE_YEAR = Pattern.compile(YEAR);
  private static final Pattern VINTAGE =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}])(?:vintage|distilled(?:\\s+in)?|빈티지|증류(?:연도)?)\\s*[:.-]?\\s*("
              + YEAR
              + ")(?!\\d)"
              + "|(?<!\\d)("
              + YEAR
              + ")[\\s-]*(?:년[\\s-]*)?(?:vintage|빈티지|증류)(?![\\p{L}\\p{N}])");
  private static final Pattern NUMBER = Pattern.compile("\\d{1,2}");
  private static final Pattern LEADING_ZEROES = Pattern.compile("^0+(?=\\d)");
  private static final Pattern ACCENTS = Pattern.compile("\\p{M}");
  private static final Pattern PERCENT = Pattern.compile("\\d+(?:[.,]\\d+)?\\s*%");
  private static final Pattern SEPARATOR = Pattern.compile("[^\\p{L}\\p{N}]+");
  private static final Pattern PEDRO_XIMENEZ = Pattern.compile("\\bpedro\\s+ximenez\\b");
  private static final Pattern CASK_STRENGTH =
      Pattern.compile("\\bcask\\s+strength\\b|캐스크\\s*스트렝스");
  private static final Pattern SINGLE_CASK = Pattern.compile("\\bsingle\\s+cask\\b|싱글\\s*캐스크");
  private static final Set<String> DESCRIPTORS =
      Set.of(
          "the",
          "a",
          "of",
          "and",
          "from",
          "by",
          "for",
          "aged",
          "year",
          "years",
          "old",
          "single",
          "malt",
          "scotch",
          "whisky",
          "whiskey",
          "distillery",
          "since",
          "established",
          "estd",
          "packaging",
          "speyside",
          "non",
          "chill",
          "filtered",
          "abv",
          "alc",
          "vol",
          "싱글",
          "몰트",
          "싱글몰트",
          "스카치",
          "위스키",
          "구형",
          "신형");
  // 생산 지역과 원산지. 판독 이름에만 붙은 경우 확정 판단에서 뺀다. 제품명에 쓰이는 지명(skye 등)은 넣지 않는다
  private static final Set<String> REGION_WORDS =
      Set.of(
          "irish",
          "kentucky",
          "tennessee",
          "아이리시",
          "켄터키",
          "테네시",
          "islay",
          "highland",
          "highlands",
          "lowland",
          "lowlands",
          "campbeltown",
          "island",
          "islands",
          "아일라",
          "하이랜드",
          "로우랜드",
          "캠벨타운");
  private static final Set<String> EDITION_TERMS =
      Set.of(
          "oak",
          "singlecask",
          "cs",
          "sherry",
          "px",
          "oloroso",
          "bourbon",
          "port",
          "rye",
          "rum",
          "fino",
          "madeira",
          "virgin",
          "double",
          "triple",
          "quarter",
          "scottish",
          "american",
          "finish",
          "sauternes",
          "marsala",
          "moscatel",
          "special",
          "limited",
          "anniversary",
          "한정판",
          "기념판");
  private static final Set<String> EDITION_MARKERS = Set.of("cask", "wood", "batch", "edition");
  private static final Map<String, String> EDITION_ALIASES =
      Map.ofEntries(
          Map.entry("캐스크", "cask"),
          Map.entry("오크", "oak"),
          Map.entry("피니시", "finish"),
          Map.entry("셰리", "sherry"),
          Map.entry("쉐리", "sherry"),
          Map.entry("올로로소", "oloroso"),
          Map.entry("버번", "bourbon"),
          Map.entry("포트", "port"),
          Map.entry("라이", "rye"),
          Map.entry("마데이라", "madeira"),
          Map.entry("피노", "fino"),
          Map.entry("버진", "virgin"),
          Map.entry("트리플", "triple"),
          Map.entry("스코티쉬", "scottish"),
          Map.entry("스코틀랜드", "scottish"),
          Map.entry("소테른", "sauternes"),
          Map.entry("마르살라", "marsala"),
          Map.entry("모스카텔", "moscatel"));

  private LabelEvidence() {}

  public static Integer ageYears(BottleLabel label) {
    String name = joinNames(label.englishName(), label.koreanName());
    String text = identifierText(label, labelText(label, name)).toLowerCase(Locale.ROOT);
    return toAgeYears(numberHint(AGE, text));
  }

  static LabelSearch search(BottleLabel label) {
    String name = joinNames(label.englishName(), label.koreanName());
    String fullText = labelText(label, name);
    var nameTerms = tokens(name).stream().sorted().toList();
    var normalized = tokens(fullText).stream().sorted().toList();
    var queryTerms = queryTerms(nameTerms);
    if (queryTerms.isEmpty()) queryTerms = queryTerms(normalized);
    var caskTerms = tokens(label.caskText()).stream().sorted().toList();
    var releaseTerms = tokens(label.editionText()).stream().sorted().toList();
    var ids = identifiers(identifierText(label, fullText));
    String vintageText = Objects.toString(label.vintageText(), "").strip();
    Integer vintageYear =
        VINTAGE_YEAR.matcher(vintageText).matches() ? Integer.valueOf(vintageText) : null;
    boolean conflicting =
        ids.conflicting()
            || (vintageYear != null
                && ids.vintageYear() != null
                && !vintageYear.equals(ids.vintageYear()));
    var edition = normalized.stream().filter(EDITION_TERMS::contains).toList();
    String preview = fullText.substring(0, Math.min(480, fullText.length()));
    return new LabelSearch(
        preview,
        normalized,
        queryTerms,
        nameTerms,
        ids.ageYears(),
        new SearchEvidence(
            edition,
            ids.batchNumber(),
            ids.caskNumber(),
            conflicting,
            caskTerms,
            releaseTerms,
            vintageYear == null ? ids.vintageYear() : vintageYear));
  }

  private static String labelText(BottleLabel label, String name) {
    return (name + " " + label.visibleText()).strip();
  }

  private static String identifierText(BottleLabel label, String fullText) {
    return fullText
        + " "
        + Objects.toString(label.caskText(), "")
        + " "
        + Objects.toString(label.editionText(), "");
  }

  static Identifiers catalogIdentifiers(String english, String korean, String age) {
    var title = identifiers(joinNames(english, korean));
    String value = Objects.toString(age, "").strip();
    Integer catalogAge =
        NUMBER.matcher(value).matches() && Integer.parseInt(value) > 0
            ? Integer.valueOf(value)
            : null;
    if (catalogAge == null) return title;
    boolean conflicting =
        title.conflicting() || (title.ageYears() != null && !catalogAge.equals(title.ageYears()));
    return new Identifiers(
        catalogAge, title.batchNumber(), title.caskNumber(), title.vintageYear(), conflicting);
  }

  static boolean regionWord(String word) {
    return REGION_WORDS.contains(word);
  }

  /**
   * 판독 모델이 옮겨 적은 한글 이름은 카탈로그와 표기가 조금씩 다르다(코리브레칸/코리브라칸). 3음절 이상의 한글 단어끼리 자모 편집 거리가 2 이하이면 같은 단어로 본다.
   * 짧은 단어는 다른 제품과 섞이기 쉬워 정확히 같아야 한다.
   */
  static boolean similarHangulWord(String read, String catalog) {
    if (read.equals(catalog)) return true;
    if (read.length() < 3 || catalog.length() < 3 || !hangul(read) || !hangul(catalog)) {
      return false;
    }
    return editDistance(jamo(read), jamo(catalog)) <= 2;
  }

  private static boolean hangul(String word) {
    return word.chars().allMatch(c -> c >= 0xAC00 && c <= 0xD7A3);
  }

  private static String jamo(String word) {
    var out = new StringBuilder();
    for (char c : word.toCharArray()) {
      int index = c - 0xAC00;
      out.append((char) ('A' + index / (21 * 28))).append((char) ('a' + (index % (21 * 28)) / 28));
      int last = index % 28;
      if (last > 0) out.append((char) ('0' + last));
    }
    return out.toString();
  }

  private static int editDistance(String a, String b) {
    int[] previous = new int[b.length() + 1];
    int[] current = new int[b.length() + 1];
    for (int j = 0; j <= b.length(); j++) previous[j] = j;
    for (int i = 1; i <= a.length(); i++) {
      current[0] = i;
      for (int j = 1; j <= b.length(); j++) {
        int replace = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
        current[j] = Math.min(replace, Math.min(previous[j], current[j - 1]) + 1);
      }
      int[] swap = previous;
      previous = current;
      current = swap;
    }
    return previous[b.length()];
  }

  static boolean identityWord(String word) {
    return word.length() >= 2
        && !EDITION_TERMS.contains(word)
        && !EDITION_MARKERS.contains(word)
        && word.chars().anyMatch(Character::isLetter);
  }

  private static List<String> queryTerms(List<String> terms) {
    return terms.stream()
        .filter(LabelEvidence::identityWord)
        .sorted(
            Comparator.comparingInt(String::length)
                .reversed()
                .thenComparing(Comparator.naturalOrder()))
        .limit(8)
        .toList();
  }

  private static Identifiers identifiers(String text) {
    String lower = text.toLowerCase(Locale.ROOT);
    var age = numberHint(AGE, lower);
    var batch = numberHint(BATCH, lower);
    var cask = numberHint(CASK, lower);
    var vintage = numberHint(VINTAGE, lower);
    Integer vintageYear = vintage.value() == null ? null : Integer.valueOf(vintage.value());
    return new Identifiers(
        toAgeYears(age),
        batch.value(),
        cask.value(),
        vintageYear,
        age.conflicting() || batch.conflicting() || cask.conflicting() || vintage.conflicting());
  }

  private static Integer toAgeYears(NumberHint age) {
    return age.value() == null || age.value().equals("0") ? null : Integer.valueOf(age.value());
  }

  private static NumberHint numberHint(Pattern pattern, String text) {
    var match = pattern.matcher(text);
    String number = null;
    while (match.find()) {
      String numberText = match.group(1) != null ? match.group(1) : match.group(2);
      String value = LEADING_ZEROES.matcher(numberText).replaceFirst("");
      if (number != null && !number.equals(value)) return new NumberHint(null, true);
      number = value;
    }
    return new NumberHint(number, false);
  }

  static Set<String> tokens(String raw) {
    String lower = Objects.toString(raw, "").toLowerCase(Locale.ROOT);
    String clean = ACCENTS.matcher(Normalizer.normalize(lower, Normalizer.Form.NFD)).replaceAll("");
    clean = Normalizer.normalize(clean, Normalizer.Form.NFC);
    clean = AGE.matcher(clean).replaceAll(" ");
    clean = BATCH.matcher(clean).replaceAll(" ");
    clean = CASK.matcher(clean).replaceAll(" ");
    clean = VINTAGE.matcher(clean).replaceAll(" ");
    clean = PERCENT.matcher(clean).replaceAll(" ");
    clean = PEDRO_XIMENEZ.matcher(clean).replaceAll("px");
    clean = CASK_STRENGTH.matcher(clean).replaceAll("cs");
    clean = SINGLE_CASK.matcher(clean).replaceAll("singlecask");
    return Arrays.stream(SEPARATOR.split(clean))
        .filter(word -> word.length() > 1 && !DESCRIPTORS.contains(word))
        .map(word -> EDITION_ALIASES.getOrDefault(word, word))
        .collect(Collectors.toSet());
  }

  private static String joinNames(String english, String korean) {
    return Objects.toString(english, "") + " " + Objects.toString(korean, "");
  }

  record Identifiers(
      Integer ageYears,
      String batchNumber,
      String caskNumber,
      Integer vintageYear,
      boolean conflicting) {}

  private record NumberHint(String value, boolean conflicting) {}
}
