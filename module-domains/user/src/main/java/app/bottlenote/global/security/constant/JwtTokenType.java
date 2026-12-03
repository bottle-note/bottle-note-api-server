package app.bottlenote.global.security.constant;

import io.jsonwebtoken.Claims;

/** JWT의 용도를 구분하는 tokenType claim 값 */
public enum JwtTokenType {
  ACCESS("access"),
  REFRESH("refresh");

  public static final String CLAIM_NAME = "tokenType";

  private final String value;

  JwtTokenType(String value) {
    this.value = value;
  }

  public String getValue() {
    return value;
  }

  /** claim에 이 종류가 명시되어 있으면 true를 반환한다 */
  public boolean isDeclaredIn(Claims claims) {
    return value.equals(claims.get(CLAIM_NAME));
  }
}
