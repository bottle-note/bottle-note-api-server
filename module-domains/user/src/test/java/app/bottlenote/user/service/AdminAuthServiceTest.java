package app.bottlenote.user.service;

import static app.bottlenote.agent.constant.AgentStatus.ACTIVE;
import static app.bottlenote.agent.constant.AgentStatus.INACTIVE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import app.bottlenote.agent.domain.Agent;
import app.bottlenote.agent.facade.AgentFacade;
import app.bottlenote.agent.fixture.InMemoryAgentRepository;
import app.bottlenote.agent.service.DefaultAgentFacade;
import app.bottlenote.agent.support.AgentKeyHasher;
import app.bottlenote.global.security.CustomAdminUserDetailsService;
import app.bottlenote.global.security.jwt.AdminJwtAuthenticationManager;
import app.bottlenote.global.security.jwt.JwtTokenProvider;
import app.bottlenote.global.security.jwt.JwtTokenValidator;
import app.bottlenote.user.constant.AdminRole;
import app.bottlenote.user.constant.UserStatus;
import app.bottlenote.user.domain.AdminUser;
import app.bottlenote.user.dto.response.TokenItem;
import app.bottlenote.user.exception.UserException;
import app.bottlenote.user.exception.UserExceptionCode;
import app.bottlenote.user.fixture.InMemoryAdminUserRepository;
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
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@Tag("unit")
@DisplayName("AdminAuthService 단위 테스트")
class AdminAuthServiceTest {

  private static final String TEST_JWT_SECRET =
      "dGVzdC1zZWNyZXQta2V5LWZvci1qd3QtdG9rZW4tZ2VuZXJhdGlvbi10ZXN0aW5nLXB1cnBvc2UtbG9uZy1lbm91Z2gtZm9yLWhtYWMtc2hhLTUxMi12ZXJzaW9uLWFuZC1pbXBvcnRhbnQtc2VjdXJpdHktaW4tbW9kZXJuLWphdmEtYXBwbGljYXRpb25z";

  private static String apiKey(char value) {
    return "bn_agent_" + String.valueOf(value).repeat(43);
  }

  InMemoryAdminUserRepository adminUserRepository;
  InMemoryAgentRepository agentRepository;
  AgentFacade agentFacade;
  AdminAuthService adminAuthService;

  JwtTokenProvider tokenProvider;

  @BeforeEach
  void setUp() {
    new JwtTokenValidator(TEST_JWT_SECRET);
    tokenProvider = new JwtTokenProvider(TEST_JWT_SECRET);
    adminUserRepository = new InMemoryAdminUserRepository();
    agentRepository = new InMemoryAgentRepository();
    agentFacade = new DefaultAgentFacade(agentRepository);

    adminAuthService =
        new AdminAuthService(
            adminUserRepository,
            tokenProvider,
            new AdminJwtAuthenticationManager(
                TEST_JWT_SECRET, new CustomAdminUserDetailsService(adminUserRepository)),
            new BCryptPasswordEncoder(),
            agentFacade);
  }

  private AdminUser saveActiveAdmin() {
    AdminUser admin =
        AdminUser.builder()
            .email("agent-admin@bottlenote.com")
            .password("encoded")
            .name("Agent Admin")
            .roles(List.of(AdminRole.ROOT_ADMIN))
            .status(UserStatus.ACTIVE)
            .build();
    return adminUserRepository.save(admin);
  }

  @Test
  @DisplayName("활성 에이전트 키로 매핑된 관리자 계정으로 로그인할 수 있다")
  void loginWithAgent_success() {
    // given
    String rawKey = apiKey('A');
    AdminUser admin = saveActiveAdmin();
    agentRepository.save(
        Agent.builder()
            .id("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")
            .profileCode("0001")
            .name("BottleNote Agent A")
            .status(ACTIVE)
            .productUserId(1L)
            .adminUserId(admin.getId())
            .apiKeyHash(AgentKeyHasher.validateAndHash(rawKey))
            .build());

    // when
    TokenItem token = adminAuthService.loginWithAgent(rawKey);

    // then
    assertThat(token.accessToken()).isNotNull();
    assertThat(token.refreshToken()).isNotNull();
  }

  @Test
  @DisplayName("에이전트 키가 API Key 형식이 아니면 400에 해당하는 예외가 발생한다")
  void loginWithAgent_malformedKey_throwsInvalidFormat() {
    // when
    UserException exception =
        assertThrows(UserException.class, () -> adminAuthService.loginWithAgent("invalid-key"));

    // then
    assertThat(exception.getExceptionCode()).isEqualTo(UserExceptionCode.AGENT_KEY_INVALID_FORMAT);
  }

  @Test
  @DisplayName("등록되지 않은 에이전트 키는 401에 해당하는 예외가 발생한다")
  void loginWithAgent_unknownKey_throwsAuthenticationFailed() {
    // given
    String unknownKey = apiKey('B');

    // when
    UserException exception =
        assertThrows(UserException.class, () -> adminAuthService.loginWithAgent(unknownKey));

    // then
    assertThat(exception.getExceptionCode())
        .isEqualTo(UserExceptionCode.AGENT_AUTHENTICATION_FAILED);
  }

  @Test
  @DisplayName("비활성 에이전트 키는 401에 해당하는 예외가 발생한다")
  void loginWithAgent_inactiveAgent_throwsAuthenticationFailed() {
    // given
    String rawKey = apiKey('C');
    agentRepository.save(
        Agent.builder()
            .id("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb")
            .profileCode("0002")
            .name("BottleNote Agent B")
            .status(INACTIVE)
            .productUserId(1L)
            .adminUserId(1L)
            .apiKeyHash(AgentKeyHasher.validateAndHash(rawKey))
            .build());

    // when
    UserException exception =
        assertThrows(UserException.class, () -> adminAuthService.loginWithAgent(rawKey));

    // then
    assertThat(exception.getExceptionCode())
        .isEqualTo(UserExceptionCode.AGENT_AUTHENTICATION_FAILED);
  }

  @Test
  @DisplayName("활성 에이전트라도 매핑된 관리자 계정이 없으면 401에 해당하는 예외가 발생한다")
  void loginWithAgent_missingAccountMapping_throwsAuthenticationFailed() {
    // given
    String rawKey = apiKey('D');
    agentRepository.save(
        Agent.builder()
            .id("cccccccc-cccc-cccc-cccc-cccccccccccc")
            .profileCode("0003")
            .name("BottleNote Agent C")
            .status(ACTIVE)
            .productUserId(1L)
            .adminUserId(Long.MAX_VALUE)
            .apiKeyHash(AgentKeyHasher.validateAndHash(rawKey))
            .build());

    // when
    UserException exception =
        assertThrows(UserException.class, () -> adminAuthService.loginWithAgent(rawKey));

    // then
    assertThat(exception.getExceptionCode())
        .isEqualTo(UserExceptionCode.AGENT_AUTHENTICATION_FAILED);
  }

  @Test
  @DisplayName("에이전트에 매핑된 관리자 계정이 비활성 상태면 401에 해당하는 예외가 발생한다")
  void loginWithAgent_inactiveAdmin_throwsAuthenticationFailed() {
    // given
    String rawKey = apiKey('E');
    AdminUser inactiveAdmin =
        AdminUser.builder()
            .email("inactive-agent-admin@bottlenote.com")
            .password("encoded")
            .name("Inactive Agent Admin")
            .roles(List.of(AdminRole.ROOT_ADMIN))
            .status(UserStatus.DELETED)
            .build();
    adminUserRepository.save(inactiveAdmin);
    agentRepository.save(
        Agent.builder()
            .id("dddddddd-dddd-dddd-dddd-dddddddddddd")
            .profileCode("0004")
            .name("BottleNote Agent D")
            .status(ACTIVE)
            .productUserId(1L)
            .adminUserId(inactiveAdmin.getId())
            .apiKeyHash(AgentKeyHasher.validateAndHash(rawKey))
            .build());

    // when
    UserException exception =
        assertThrows(UserException.class, () -> adminAuthService.loginWithAgent(rawKey));

    // then
    assertThat(exception.getExceptionCode())
        .isEqualTo(UserExceptionCode.AGENT_AUTHENTICATION_FAILED);
  }

  @Test
  @DisplayName("refresh 토큰으로 재발급을 요청할 때 새 토큰을 발급한다")
  void refresh_withRefreshToken_reissues() {
    // given
    AdminUser admin = saveActiveAdmin();
    String refreshToken =
        tokenProvider.createAdminRefreshToken(admin.getEmail(), admin.getRoles(), admin.getId());
    admin.updateRefreshToken(refreshToken);

    // when
    TokenItem token = adminAuthService.refresh(refreshToken);

    // then
    assertThat(token.accessToken()).isNotBlank();
    assertThat(token.refreshToken()).isNotBlank();
    assertThat(admin.getRefreshToken()).isEqualTo(token.refreshToken());
  }

  @Test
  @DisplayName("tokenType claim이 없는 배포 전 refresh 토큰으로 재발급을 요청할 때 새 토큰을 발급한다")
  void refresh_withLegacyRefreshToken_reissues() {
    // given
    AdminUser admin = saveActiveAdmin();
    String legacyRefreshToken = legacyAdminToken(admin);
    admin.updateRefreshToken(legacyRefreshToken);

    // when
    TokenItem token = adminAuthService.refresh(legacyRefreshToken);

    // then
    assertThat(token.accessToken()).isNotBlank();
    assertThat(token.refreshToken()).isNotBlank();
  }

  @Test
  @DisplayName("access 종류로 명시된 토큰으로 재발급을 요청할 때 INVALID_REFRESH_TOKEN 예외가 발생한다")
  void refresh_withAccessToken_throwsInvalidRefreshToken() {
    // given
    AdminUser admin = saveActiveAdmin();
    String accessToken =
        tokenProvider.createAdminAccessToken(admin.getEmail(), admin.getRoles(), admin.getId());
    // 저장소 조회가 통과하더라도 토큰 종류 검사로 거부되는지 확인한다
    admin.updateRefreshToken(accessToken);

    // when
    UserException exception =
        assertThrows(UserException.class, () -> adminAuthService.refresh(accessToken));

    // then
    assertThat(exception.getExceptionCode()).isEqualTo(UserExceptionCode.INVALID_REFRESH_TOKEN);
  }

  private static String legacyAdminToken(AdminUser admin) {
    Date now = new Date();
    return Jwts.builder()
        .setSubject(admin.getEmail())
        .claim(JwtTokenProvider.KEY_ROLES, AdminRole.ROOT_ADMIN.name())
        .claim("userId", admin.getId())
        .claim("isAdmin", true)
        .setIssuedAt(now)
        .setExpiration(new Date(now.getTime() + 60_000))
        .signWith(
            Keys.hmacShaKeyFor(Decoders.BASE64.decode(TEST_JWT_SECRET)), SignatureAlgorithm.HS512)
        .compact();
  }
}
