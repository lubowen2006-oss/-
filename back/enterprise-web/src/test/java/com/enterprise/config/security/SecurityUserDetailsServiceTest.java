package com.enterprise.config.security;

import com.enterprise.entity.SysUser;
import com.enterprise.service.SysUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WO-09：Spring Security UserDetails 加载纯单元测试。
 */
@ExtendWith(MockitoExtension.class)
class SecurityUserDetailsServiceTest {

    @Mock
    private SysUserService sysUserService;

    private SecurityUserDetailsService securityUserDetailsService;

    @BeforeEach
    void setUp() {
        securityUserDetailsService = new SecurityUserDetailsService(sysUserService);
    }

    private SysUser user(Integer status) {
        SysUser user = new SysUser();
        user.setId(9L);
        user.setUsername("bob");
        user.setPassword("$2a$10$test-only-hash");
        user.setStatus(status);
        return user;
    }

    @Test
    @DisplayName("正常用户加载角色与权限，authorities 与 service 返回值一致")
    void shouldLoadAuthorities_whenUserEnabled() {
        when(sysUserService.getByUsername("bob")).thenReturn(user(1));
        when(sysUserService.getAuthorityCodes(9L))
                .thenReturn(List.of("ROLE_ADMIN", "leave:approve", "user:list"));

        UserDetails details = securityUserDetailsService.loadUserByUsername("bob");

        assertThat(details.getUsername()).isEqualTo("bob");
        assertThat(details.getPassword()).isEqualTo("$2a$10$test-only-hash");
        assertThat(details.isEnabled()).isTrue();
        assertThat(details.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_ADMIN", "leave:approve", "user:list");
        verify(sysUserService).getAuthorityCodes(9L);
    }

    @Test
    @DisplayName("用户不存在时抛 UsernameNotFoundException")
    void shouldThrowUsernameNotFound_whenUserMissing() {
        when(sysUserService.getByUsername("ghost")).thenReturn(null);

        assertThatThrownBy(() -> securityUserDetailsService.loadUserByUsername("ghost"))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessageContaining("用户不存在");
    }

    @Test
    @DisplayName("status=0 的账号抛 DisabledException")
    void shouldThrowDisabled_whenUserDisabled() {
        when(sysUserService.getByUsername("bob")).thenReturn(user(0));

        assertThatThrownBy(() -> securityUserDetailsService.loadUserByUsername("bob"))
                .isInstanceOf(DisabledException.class)
                .hasMessageContaining("账号已禁用");
    }

    @Test
    @DisplayName("status=null 的账号按禁用处理")
    void shouldThrowDisabled_whenStatusNull() {
        when(sysUserService.getByUsername("bob")).thenReturn(user(null));

        assertThatThrownBy(() -> securityUserDetailsService.loadUserByUsername("bob"))
                .isInstanceOf(DisabledException.class);
    }
}
