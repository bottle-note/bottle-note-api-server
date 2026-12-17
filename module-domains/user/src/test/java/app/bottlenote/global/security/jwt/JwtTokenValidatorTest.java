package app.bottlenote.global.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.global.security.constant.JwtTokenType;
import app.bottlenote.user.constant.AdminRole;
import app.bottlenote.user.constant.UserType;
import app.bottlenote.user.dto.response.TokenItem;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] JWT 토큰 종류 검증")
class JwtTokenValidatorTest {

  private static final String TEST_JWT_SECRET =
      "dGVzdC1zZWNyZXQta2V5LWZvci1qd3QtdG9rZW4tZ2VuZXJhdGlvbi10ZXN0aW5nLXB1cnBvc2UtbG9uZy1lbm91Z2gtZm9yLWhtYWMtc2hhLTUxMi12ZXJzaW9uLWFuZC1pbXBvcnRhbnQtc2VjdXJpdHktaW4tbW9kZXJuLWphdmEtYXBwbGljYXRpb25z";

  private final JwtTokenProvider tokenProvider = new JwtTokenProvider(TEST_JWT_SECRET);

  @BeforeEach
  void setUp() {
    new JwtTokenValidator(TEST_JWT_SECRET);
  }

  @Test
  @DisplayName("사용자 토큰을 발급할 때 access와 refresh에 각각 tokenType claim을 넣는다")
  void generateToken_putsTokenTypeClaim() {
    // when
    TokenItem token = tokenProvider.generateToken("user@bottlenote.com", UserType.ROLE_USER, 1L);

    // then
    assertThat(tokenTypeOf(token.accessToken())).isEqualTo("access");
    assertThat(tokenTypeOf(token.refreshToken())).isEqualTo("refresh");
  }

  @Test
  @DisplayName("admin 토큰을 발급할 때 access와 refresh에 각각 tokenType claim을 넣는다")
  void generateAdminToken_putsTokenTypeClaim() {
    // when
    TokenItem token =
        tokenProvider.generateAdminToken(
            "admin@bottlenote.com", List.of(AdminRole.ROOT_ADMIN), 1L);

    // then
    assertThat(tokenTypeOf(token.accessToken())).isEqualTo("access");
    assertThat(tokenTypeOf(token.refreshToken())).isEqualTo("refresh");
  }

  @Test
  @DisplayName("access 토큰을 검사할 때 Bearer 인증에는 통과하고 재발급에는 거부한다")
  void accessToken_isAccessOnly() {
    // given
    String accessToken =
        tokenProvider.createAccessToken("user@bottlenote.com", UserType.ROLE_USER, 1L);

    // when & then
    assertThat(JwtTokenValidator.validateAccessToken(accessToken)).isTrue();
    assertThat(JwtTokenValidator.validateRefreshToken(accessToken)).isFalse();
  }

  @Test
  @DisplayName("refresh 토큰을 검사할 때 Bearer 인증에는 거부하고 재발급에는 통과한다")
  void refreshToken_isRefreshOnly() {
    // given
    String refreshToken =
        tokenProvider.createRefreshToken("user@bottlenote.com", UserType.ROLE_USER, 1L);

    // when & then
    assertThat(JwtTokenValidator.validateAccessToken(refreshToken)).isFalse();
    assertThat(JwtTokenValidator.validateRefreshToken(refreshToken)).isTrue();
  }

  @Test
  @DisplayName("admin refresh 토큰을 검사할 때 Bearer 인증에는 거부한다")
  void adminRefreshToken_isRejectedForAccess() {
    // given
    String refreshToken =
        tokenProvider.createAdminRefreshToken(
            "admin@bottlenote.com", List.of(AdminRole.ROOT_ADMIN), 1L);

    // when & then
    assertThat(JwtTokenValidator.validateAccessToken(refreshToken)).isFalse();
    assertThat(JwtTokenValidator.validateRefreshToken(refreshToken)).isTrue();
  }

  @Test
  @DisplayName("tokenType claim이 없는 배포 전 토큰을 검사할 때 Bearer 인증과 재발급 모두 통과한다")
  void legacyToken_isAcceptedForBoth() {
    // given
    String legacyToken = legacyToken("user@bottlenote.com");

    // when & then
    assertThat(JwtTokenValidator.validateAccessToken(legacyToken)).isTrue();
    assertThat(JwtTokenValidator.validateRefreshToken(legacyToken)).isTrue();
  }

  private static String tokenTypeOf(String token) {
    Claims claims =
        Jwts.parserBuilder()
            .setSigningKey(Keys.hmacShaKeyFor(Decoders.BASE64.decode(TEST_JWT_SECRET)))
            .build()
            .parseClaimsJws(token)
            .getBody();
    return claims.get(JwtTokenType.CLAIM_NAME, String.class);
  }

  private static String legacyToken(String email) {
    Date now = new Date();
    return Jwts.builder()
        .setSubject(email)
        .claim(JwtTokenProvider.KEY_ROLES, UserType.ROLE_USER.name())
        .claim("userId", 1L)
        .setIssuedAt(now)
        .setExpiration(new Date(now.getTime() + 60_000))
        .signWith(
            Keys.hmacShaKeyFor(Decoders.BASE64.decode(TEST_JWT_SECRET)), SignatureAlgorithm.HS512)
        .compact();
  }
}
