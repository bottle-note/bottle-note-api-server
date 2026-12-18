package app.bottlenote.vision.domain;

import java.util.Locale;
import java.util.stream.Stream;

/** 목록 검색어. 라벨의 영문 이름, 한글 이름, 보이는 글자에서 대소문자를 가리지 않고 포함 여부를 본다. */
public final class LabelKeyword {
  /** LIKE 패턴에서 쓰는 이스케이프 문자. 저장소 쿼리의 escape 절과 같아야 한다. */
  public static final char ESCAPE = '!';

  private LabelKeyword() {}

  /** 앞뒤 공백을 떼고 소문자로 바꾼다. 비어 있으면 null을 돌려준다. */
  public static String normalize(String keyword) {
    if (keyword == null || keyword.isBlank()) {
      return null;
    }
    return keyword.strip().toLowerCase(Locale.ROOT);
  }

  /** 검색어의 %와 _를 글자 그대로 찾는 LIKE 패턴을 만든다. 검색어가 비어 있으면 null이다. */
  public static String toLikePattern(String keyword) {
    String normalized = normalize(keyword);
    if (normalized == null) {
      return null;
    }
    return "%" + normalized.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
  }

  public static boolean matches(BottleLabel label, String keyword) {
    String normalized = normalize(keyword);
    if (normalized == null) {
      return true;
    }
    if (label == null) {
      return false;
    }
    return Stream.of(label.englishName(), label.koreanName(), label.visibleText())
        .anyMatch(text -> text != null && text.toLowerCase(Locale.ROOT).contains(normalized));
  }
}
