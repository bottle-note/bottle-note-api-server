package app.bottlenote.global.security;

import app.bottlenote.user.constant.UserType;
import app.bottlenote.user.domain.User;
import app.bottlenote.user.repository.OauthRepository;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

  private final OauthRepository oauthRepository;

  @Override
  @Transactional(readOnly = true)
  public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {

    User customUser =
        oauthRepository
            .findByEmail(email)
            .orElseThrow(() -> new UsernameNotFoundException("사용자를 찾을 수 없습니다."));

    // 탈퇴는 status만 바꾸고 email을 유지하므로 탈퇴 사용자의 토큰도 여기서 막는다
    if (!customUser.isAlive()) {
      throw new UsernameNotFoundException("탈퇴한 사용자입니다.");
    }

    List<GrantedAuthority> authorities = new ArrayList<>();
    authorities.add(new SimpleGrantedAuthority(customUser.getRole().toString()));

    return new CustomUserContext(customUser, authorities);
  }

  public UserDetails loadAnonymousUser() throws UsernameNotFoundException {
    User dAnonymousUser =
        User.builder().id(-4L).nickName("익명 사용자").email("AnonymousUser@email.com").build();
    List<GrantedAuthority> authorities = new ArrayList<>();
    authorities.add(new SimpleGrantedAuthority(UserType.ROLE_ANONYMOUS.toString()));
    return new CustomUserContext(dAnonymousUser, authorities);
  }
}
