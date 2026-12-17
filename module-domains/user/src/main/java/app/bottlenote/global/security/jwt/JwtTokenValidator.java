package app.bottlenote.global.security.jwt;

import app.bottlenote.global.security.constant.JwtTokenType;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.security.Key;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class JwtTokenValidator {

  private static Key secretKey;

  public JwtTokenValidator(@Value("${security.jwt.secret-key}") String secret) {
    byte[] keyBytes = Decoders.BASE64.decode(secret);
    secretKey = Keys.hmacShaKeyFor(keyBytes);
  }

  /** 토큰의 유효성을 검사하는 메소드 */
  public static boolean validateToken(String token)
      throws io.jsonwebtoken.security.SecurityException,
          MalformedJwtException,
          ExpiredJwtException,
          UnsupportedJwtException,
          IllegalArgumentException,
          CustomJwtException {
    parseClaims(token);
    return true;
  }

  /** Bearer 인증에 쓸 수 있는 토큰인지 검사한다. refresh 용도로 명시된 토큰은 false를 반환한다. */
  public static boolean validateAccessToken(String token) {
    // tokenType claim이 없는 배포 전 토큰은 access로 받아들인다(배포 즉시 전원 로그아웃 방지, 최대 14일 뒤 모두 만료)
    return !JwtTokenType.REFRESH.isDeclaredIn(parseClaims(token));
  }

  /** 재발급에 쓸 수 있는 토큰인지 검사한다. access 용도로 명시된 토큰은 false를 반환한다. */
  public static boolean validateRefreshToken(String token) {
    // tokenType claim이 없는 배포 전 refresh token도 재발급을 허용한다
    return !JwtTokenType.ACCESS.isDeclaredIn(parseClaims(token));
  }

  private static Claims parseClaims(String token) {
    if (token == null || token.trim().isEmpty()) {
      log.warn("토큰이 존재하지 않습니다.");
      throw new CustomJwtException(CustomJwtExceptionCode.EMPTY_JWT_TOKEN);
    }
    return Jwts.parserBuilder().setSigningKey(secretKey).build().parseClaimsJws(token).getBody();
  }
}
