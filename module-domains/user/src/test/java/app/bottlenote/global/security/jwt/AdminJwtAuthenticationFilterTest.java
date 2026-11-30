package app.bottlenote.global.security.jwt;

import static app.bottlenote.global.annotation.SecurityPolicy.AuthType.REQUIRED_AUTH;
import static org.assertj.core.api.Assertions.assertThat;

import app.bottlenote.global.security.CustomAdminUserDetailsService;
import app.bottlenote.global.security.constant.MaliciousPathPattern;
import app.bottlenote.global.security.policy.SecurityPolicyRegistry;
import app.bottlenote.global.security.policy.SecurityPolicyRoute;
import app.bottlenote.user.constant.AdminRole;
import app.bottlenote.user.constant.UserStatus;
import app.bottlenote.user.domain.AdminUser;
import app.bottlenote.user.fixture.InMemoryAdminUserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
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

@Tag("unit")
@DisplayName("[unit] admin JWT 필터의 토큰 종류 판정")
class AdminJwtAuthenticationFilterTest {

  private static final String TEST_JWT_SECRET =
      "dGVzdC1zZWNyZXQta2V5LWZvci1qd3QtdG9rZW4tZ2VuZXJhdGlvbi10ZXN0aW5nLXB1cnBvc2UtbG9uZy1lbm91Z2gtZm9yLWhtYWMtc2hhLTUxMi12ZXJzaW9uLWFuZC1pbXBvcnRhbnQtc2VjdXJpdHktaW4tbW9kZXJuLWphdmEtYXBwbGljYXRpb25z";
  private static final String REQUIRED_PATH = "/admin/api/v1/users";

  private final JwtTokenProvider tokenProvider = new JwtTokenProvider(TEST_JWT_SECRET);
  private InMemoryAdminUserRepository adminUserRepository;
  private AdminJwtAuthenticationFilter filter;
  private AdminUser admin;

  @BeforeEach
  void setUp() {
    new JwtTokenValidator(TEST_JWT_SECRET);
    adminUserRepository = new InMemoryAdminUserRepository();
    SecurityPolicyRegistry policyRegistry =
        new SecurityPolicyRegistry(
            List.of(SecurityPolicyRoute.explicit("GET", REQUIRED_PATH, REQUIRED_AUTH)));
    filter =
        new AdminJwtAuthenticationFilter(
            new AdminJwtAuthenticationManager(
                TEST_JWT_SECRET, new CustomAdminUserDetailsService(adminUserRepository)),
            policyRegistry,
            request -> MaliciousPathPattern.matchesUnder(request, "/admin/api"));
    admin =
        adminUserRepository.save(
            AdminUser.builder()
                .email("admin@bottlenote.com")
                .password("encoded")
                .name("Admin")
                .roles(List.of(AdminRole.ROOT_ADMIN))
                .status(UserStatus.ACTIVE)
                .build());
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  @DisplayName("admin access 토큰으로 요청할 때 인증 컨텍스트를 설정한다")
  void accessToken_authenticates() throws Exception {
    // given
    String accessToken =
        tokenProvider.createAdminAccessToken(admin.getEmail(), admin.getRoles(), admin.getId());

    // when
    MockHttpServletRequest request = filter(accessToken);

    // then
    assertThat(request.getAttribute("exception")).isNull();
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
  }

  @Test
  @DisplayName("admin refresh 토큰을 Bearer로 요청할 때 유효하지 않은 토큰으로 처리하고 인증하지 않는다")
  void refreshToken_isRejected() throws Exception {
    // given
    String refreshToken =
        tokenProvider.createAdminRefreshToken(admin.getEmail(), admin.getRoles(), admin.getId());

    // when
    MockHttpServletRequest request = filter(refreshToken);

    // then
    assertThat(request.getAttribute("exception")).isInstanceOf(MalformedJwtException.class);
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
  }

  @Test
  @DisplayName("tokenType claim이 없는 배포 전 admin 토큰으로 요청할 때 기존처럼 인증한다")
  void legacyToken_authenticates() throws Exception {
    // given
    Date now = new Date();
    String legacyToken =
        Jwts.builder()
            .setSubject(admin.getEmail())
            .claim(JwtTokenProvider.KEY_ROLES, AdminRole.ROOT_ADMIN.name())
            .claim("userId", admin.getId())
            .claim("isAdmin", true)
            .setIssuedAt(now)
            .setExpiration(new Date(now.getTime() + 60_000))
            .signWith(
                Keys.hmacShaKeyFor(Decoders.BASE64.decode(TEST_JWT_SECRET)),
                SignatureAlgorithm.HS512)
            .compact();

    // when
    MockHttpServletRequest request = filter(legacyToken);

    // then
    assertThat(request.getAttribute("exception")).isNull();
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
  }

  private MockHttpServletRequest filter(String token) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", REQUIRED_PATH);
    request.addHeader("Authorization", "Bearer " + token);
    filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
    return request;
  }
}
