package app.bottlenote.alcohols.service;

import app.bottlenote.alcohols.domain.AlcoholLabelCatalogSource.Data;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** 두 글자로 후보를 좁힌 뒤 실제 부분 일치를 확인한다. 게시 후에는 색인을 수정하지 않는다. */
final class AlcoholLabelIndex {
  static final int MAX_ROWS = 20_000;
  private static final int MAX_PAIRS = 10_000;
  private static final Pattern MARKS = Pattern.compile("\\p{M}");
  private static final Pattern NUMERIC_AGE = Pattern.compile("0?[1-9]|[1-9][0-9]");
  private final List<Entry> entries;
  private final boolean splitHangul;
  private final boolean foldAccents;
  private final Map<Integer, BitSet> pairs = new HashMap<>();

  static final class Invalid extends IllegalArgumentException {
    Invalid(String reason) {
      super(reason);
    }
  }

  private record Entry(AlcoholLabelCandidateItem item, String kor, String eng, int age) {}

  AlcoholLabelIndex(Data data) {
    splitHangul = data.splitHangul();
    foldAccents = data.foldAccents();
    var rows = data.rows();
    if (rows.isEmpty() || rows.size() > MAX_ROWS)
      throw new Invalid("사전 크기 오류 count=" + rows.size());
    entries = new ArrayList<>(rows.size());
    long last = 0;
    for (var item : rows) {
      if (item == null
          || item.alcoholId() == null
          || item.alcoholId() <= last
          || item.korName() == null
          || item.engName() == null
          || (item.korName().isBlank() && item.engName().isBlank())) {
        throw new Invalid("사전 항목 오류 position=" + entries.size());
      }
      last = item.alcoholId();
      var entry = new Entry(item, fold(item.korName()), fold(item.engName()), age(item.age()));
      index(entry.kor(), entries.size());
      index(entry.eng(), entries.size());
      entries.add(entry);
    }
  }

  private void index(String name, int position) {
    for (int i = 1; i < name.length(); i++) {
      int key = pair(name, i);
      pairs.computeIfAbsent(key, ignored -> new BitSet()).set(position);
      if (pairs.size() > MAX_PAIRS) throw new Invalid("사전 색인 상한 초과");
    }
  }

  List<AlcoholLabelCandidateItem> find(AlcoholLabelSearchInfo query) {
    var matches = new BitSet();
    for (String raw : query.terms()) {
      String term = fold(raw);
      if (term.isEmpty()) continue;
      BitSet subset = null;
      for (int i = 1; i < term.length(); i++) {
        var positions = pairs.get(pair(term, i));
        if (positions == null) {
          subset = new BitSet();
          break;
        }
        if (subset == null) subset = (BitSet) positions.clone();
        else subset.and(positions);
        if (subset.isEmpty()) break;
      }
      if (subset == null) {
        subset = new BitSet();
        subset.set(0, entries.size());
      }
      for (int i = subset.nextSetBit(0); i >= 0; i = subset.nextSetBit(i + 1)) {
        Entry entry = entries.get(i);
        if (query.ageYears() != null && entry.age() != 0 && entry.age() != query.ageYears())
          continue;
        if (entry.kor().contains(term) || entry.eng().contains(term)) matches.set(i);
      }
    }
    return matches.stream().mapToObj(i -> entries.get(i).item()).toList();
  }

  private static int pair(String text, int end) {
    return (text.charAt(end - 1) << 16) | text.charAt(end);
  }

  private static int age(String value) {
    String age = value == null ? "" : value.replaceAll("^ +| +$", "");
    return NUMERIC_AGE.matcher(age).matches() ? Integer.parseInt(age) : 0;
  }

  private String fold(String text) {
    String value = text.toLowerCase(Locale.ROOT);
    if (splitHangul || foldAccents) value = Normalizer.normalize(value, Normalizer.Form.NFKD);
    if (foldAccents)
      value = MARKS.matcher(value).replaceAll("").replace('ø', 'o').replace('ł', 'l');
    if (!splitHangul) value = Normalizer.normalize(value, Normalizer.Form.NFC);
    return value.replace("ß", "ss").replace("æ", "ae").replace("œ", "oe");
  }
}
