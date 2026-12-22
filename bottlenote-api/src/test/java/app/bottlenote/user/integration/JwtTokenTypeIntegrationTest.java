package app.bottlenote.user.integration;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import app.bottlenote.IntegrationTestSupport;
import app.bottlenote.global.security.jwt.JwtTokenProvider;
import app.bottlenote.user.domain.User;
import app.bottlenote.user.dto.response.TokenItem;
import app.bottlenote.user.fixture.UserTestFactory;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.util.Date;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@Tag("integration")
@DisplayName("[integration] JWT 토큰 종류에 따른 인증과 재발급")
class JwtTokenTypeIntegrationTest extends IntegrationTestSupport {

  private static final String PROTECTED_URI = "/api/v1/users/current";
  private static final String REISSUE_URI = "/api/v2/auth/reissue";

  @Autowired private UserTestFactory userTestFactory;

  @Value("${security.jwt.secret-key}")
  private String secretKey;

  @Test
  @DisplayName("access 토큰으로 인증 필수 API를 호출할 때 200을 반환한다")
  void access_토큰으로_인증_필수_API를_호출할_수_있다() {
    // given
    TokenItem token = getToken(userTestFactory.persistUser());

    // when
    MvcTestResult result = callProtected(token.accessToken());

    // then
    result.assertThat().hasStatusOk();
  }

  @Test
  @DisplayName("refresh 토큰을 Bearer로 인증 필수 API를 호출할 때 401을 반환한다")
  void refresh_토큰으로_인증_필수_API를_호출할_수_없다() {
    // given
    TokenItem token = getToken(userTestFactory.persistUser());

    // when
    MvcTestResult result = callProtected(token.refreshToken());

    // then
    result.assertThat().hasStatus(HttpStatus.UNAUTHORIZED);
  }

  @Test
  @DisplayName("tokenType claim이 없는 배포 전 토큰으로 인증 필수 API를 호출할 때 200을 반환한다")
  void 배포_전_토큰으로_인증_필수_API를_호출할_수_있다() {
    // given
    User user = userTestFactory.persistUser();

    // when
    MvcTestResult result = callProtected(legacyToken(user));

    // then
    result.assertThat().hasStatusOk();
  }

  @Test
  @DisplayName("refresh 토큰으로 재발급을 요청할 때 200을 반환한다")
  void refresh_토큰으로_재발급할_수_있다() {
    // given
    TokenItem token = getToken(userTestFactory.persistUser());

    // when
    MvcTestResult result = reissue(token.refreshToken());

    // then
    result.assertThat().hasStatusOk();
  }

  @Test
  @DisplayName("access 토큰으로 재발급을 요청할 때 401을 반환한다")
  void access_토큰으로_재발급할_수_없다() {
    // given
    TokenItem token = getToken(userTestFactory.persistUser());

    // when
    MvcTestResult result = reissue(token.accessToken());

    // then
    result.assertThat().hasStatus(HttpStatus.UNAUTHORIZED);
  }

  private MvcTestResult callProtected(String token) {
    return mockMvcTester
        .get()
        .uri(PROTECTED_URI)
        .header("Authorization", "Bearer " + token)
        .exchange();
  }

  private MvcTestResult reissue(String token) {
    return mockMvcTester
        .post()
        .uri(REISSUE_URI)
        .header("refresh-token", token)
        .with(csrf())
        .exchange();
  }

  private String legacyToken(User user) {
    Date now = new Date();
    return Jwts.builder()
        .setSubject(user.getEmail())
        .claim(JwtTokenProvider.KEY_ROLES, user.getRole().name())
        .claim("userId", user.getId())
        .setIssuedAt(now)
        .setExpiration(new Date(now.getTime() + 60_000))
        .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secretKey)), SignatureAlgorithm.HS512)
        .compact();
  }
}
