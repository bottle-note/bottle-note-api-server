package app.bottlenote.global.security.jwt;

import static app.bottlenote.global.annotation.SecurityPolicy.AuthType.REQUIRED_AUTH;
import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.global.security.CustomUserDetailsService;
import app.bottlenote.global.security.policy.SecurityPolicyRegistry;
import app.bottlenote.global.security.policy.SecurityPolicyRoute;
import app.bottlenote.user.constant.SocialType;
import app.bottlenote.user.constant.UserType;
import app.bottlenote.user.domain.User;
import app.bottlenote.user.fake.FakeOauthRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

@Tag("unit")
@DisplayName("[unit] product JWT 필터의 토큰 판정")
class JwtAuthenticationFilterTest {

  private static final String TEST_JWT_SECRET =
      "dGVzdC1zZWNyZXQta2V5LWZvci1qd3QtdG9rZW4tZ2VuZXJhdGlvbi10ZXN0aW5nLXB1cnBvc2UtbG9uZy1lbm91Z2gtZm9yLWhtYWMtc2hhLTUxMi12ZXJzaW9uLWFuZC1pbXBvcnRhbnQtc2VjdXJpdHktaW4tbW9kZXJuLWphdmEtYXBwbGljYXRpb25z";
  private static final String REQUIRED_PATH = "/api/v1/likes";

  private final JwtTokenProvider tokenProvider = new JwtTokenProvider(TEST_JWT_SECRET);
  private FakeOauthRepository oauthRepository;
  private JwtAuthenticationFilter filter;
  private User user;

  @BeforeEach
  void setUp() {
    new JwtTokenValidator(TEST_JWT_SECRET);
    oauthRepository = new FakeOauthRepository();
    SecurityPolicyRegistry policyRegistry =
        new SecurityPolicyRegistry(
            List.of(SecurityPolicyRoute.explicit("PUT", REQUIRED_PATH, REQUIRED_AUTH)));
    filter =
        new JwtAuthenticationFilter(
            new JwtAuthenticationManager(
                TEST_JWT_SECRET, new CustomUserDetailsService(oauthRepository)),
            policyRegistry);
    user = oauthRepository.save(user("user@bottlenote.com"));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  @DisplayName("access 토큰으로 요청할 때 인증 컨텍스트를 설정한다")
  void accessToken_authenticates() throws Exception {
    // given
    String accessToken =
        tokenProvider.createAccessToken(user.getEmail(), user.getRole(), user.getId());

    // when
    MockHttpServletRequest request = filter(accessToken);

    // then
    assertThat(request.getAttribute("exception")).isNull();
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
  }

  @Test
  @DisplayName("refresh 토큰을 Bearer로 요청할 때 유효하지 않은 토큰으로 처리하고 인증하지 않는다")
  void refreshToken_isRejected() throws Exception {
    // given
    String refreshToken =
        tokenProvider.createRefreshToken(user.getEmail(), user.getRole(), user.getId());

    // when
    MockHttpServletRequest request = filter(refreshToken);

    // then
    assertThat(request.getAttribute("exception")).isInstanceOf(MalformedJwtException.class);
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
  }

  @Test
  @DisplayName("tokenType claim이 없는 배포 전 토큰으로 요청할 때 기존처럼 인증한다")
  void legacyToken_authenticates() throws Exception {
    // given
    String legacyToken = legacyToken(user.getEmail());

    // when
    MockHttpServletRequest request = filter(legacyToken);

    // then
    assertThat(request.getAttribute("exception")).isNull();
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
  }

  @Test
  @DisplayName("탈퇴한 사용자의 access 토큰으로 요청할 때 인증 실패로 처리하고 예외를 밖으로 던지지 않는다")
  void withdrawnUserToken_isRejected() throws Exception {
    // given
    String accessToken =
        tokenProvider.createAccessToken(user.getEmail(), user.getRole(), user.getId());
    user.withdrawUser();

    // when
    MockHttpServletRequest request = filter(accessToken);

    // then
    assertThat(request.getAttribute("exception")).isInstanceOf(UsernameNotFoundException.class);
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
  }

  @Test
  @DisplayName("존재하지 않는 사용자의 토큰으로 요청할 때 인증 실패로 처리하고 예외를 밖으로 던지지 않는다")
  void unknownUserToken_isRejected() throws Exception {
    // given
    String accessToken =
        tokenProvider.createAccessToken("unknown@bottlenote.com", UserType.ROLE_USER, 999L);

    // when
    MockHttpServletRequest request = filter(accessToken);

    // then
    assertThat(request.getAttribute("exception")).isInstanceOf(UsernameNotFoundException.class);
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
  }

  private MockHttpServletRequest filter(String token) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("PUT", REQUIRED_PATH);
    request.addHeader("Authorization", "Bearer " + token);
    filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
    return request;
  }

  private static User user(String email) {
    return User.builder()
        .email(email)
        .nickName(email)
        .socialType(new ArrayList<>(List.of(SocialType.KAKAO)))
        .role(UserType.ROLE_USER)
        .build();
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
