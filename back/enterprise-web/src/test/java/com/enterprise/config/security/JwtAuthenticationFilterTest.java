package com.enterprise.config.security;

import com.enterprise.common.context.UserContext;
import com.enterprise.entity.SysUser;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-09：JWT 认证过滤器纯单元测试。
 *
 * <p>断言在 filterChain 回调内捕获（过滤器 finally 会清理上下文），
 * 同时验证每个分支都继续执行过滤链。</p>
 */
@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    private static final String TEST_SECRET = "wo09-unit-test-secret-key-0123456789-abcdef";

    @Mock
    private UserDetailsService userDetailsService;

    @Mock
    private TokenBlacklistService tokenBlacklistService;

    @Mock
    private FilterChain filterChain;

    private JwtTokenProvider tokenProvider;
    private JwtAuthenticationFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    private final AtomicReference<Authentication> capturedAuthentication = new AtomicReference<>();
    private final AtomicReference<Long> capturedUserId = new AtomicReference<>();
    private final AtomicReference<String> capturedRole = new AtomicReference<>();
    private final AtomicReference<Boolean> chainInvoked = new AtomicReference<>(false);

    @BeforeEach
    void setUp() throws Exception {
        tokenProvider = new JwtTokenProvider(TEST_SECRET, 8);
        filter = new JwtAuthenticationFilter(tokenProvider, userDetailsService, tokenBlacklistService);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        doAnswer(invocation -> {
            capturedAuthentication.set(SecurityContextHolder.getContext().getAuthentication());
            capturedUserId.set(UserContext.getUserId());
            capturedRole.set(UserContext.getRole());
            chainInvoked.set(true);
            return null;
        }).when(filterChain).doFilter(any(), any());
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        SecurityContextHolder.clearContext();
    }

    private String tokenFor(Long userId, String username) {
        SysUser user = new SysUser();
        user.setId(userId);
        user.setUsername(username);
        user.setStatus(1);
        return tokenProvider.generateToken(user);
    }

    private UserDetails adminDetails() {
        return User.withUsername("bob")
                .password("irrelevant-hash")
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"),
                        new SimpleGrantedAuthority("leave:approve"))
                .build();
    }

    @Test
    @DisplayName("有效 token 建立认证并写入 UserContext，随后过滤链继续")
    void shouldAuthenticateAndPopulateUserContext_whenTokenValid() throws Exception {
        String token = tokenFor(5L, "bob");
        request.addHeader("Authorization", "Bearer " + token);
        when(tokenBlacklistService.isBlacklisted(anyString())).thenReturn(false);
        when(userDetailsService.loadUserByUsername("bob")).thenReturn(adminDetails());

        filter.doFilter(request, response, filterChain);

        assertThat(chainInvoked.get()).isTrue();
        assertThat(capturedAuthentication.get()).isNotNull();
        assertThat(capturedAuthentication.get().getName()).isEqualTo("bob");
        assertThat(capturedAuthentication.get().getAuthorities())
                .extracting(a -> a.getAuthority())
                .containsExactlyInAnyOrder("ROLE_ADMIN", "leave:approve");
        assertThat(capturedUserId.get()).isEqualTo(5L);
        assertThat(capturedRole.get()).isEqualTo("admin");
        verify(filterChain).doFilter(any(), any());
    }

    @Test
    @DisplayName("普通员工 token 的 UserContext.role 为 employee")
    void shouldSetEmployeeRole_whenUserHasNoAdminAuthority() throws Exception {
        String token = tokenFor(6L, "carol");
        request.addHeader("Authorization", "Bearer " + token);
        when(tokenBlacklistService.isBlacklisted(anyString())).thenReturn(false);
        when(userDetailsService.loadUserByUsername("carol")).thenReturn(
                User.withUsername("carol")
                        .password("irrelevant-hash")
                        .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))
                        .build());

        filter.doFilter(request, response, filterChain);

        assertThat(capturedUserId.get()).isEqualTo(6L);
        assertThat(capturedRole.get()).isEqualTo("employee");
    }

    @Test
    @DisplayName("jti 命中黑名单时不认证，但仍继续过滤链")
    void shouldNotAuthenticate_whenTokenBlacklisted() throws Exception {
        String token = tokenFor(5L, "bob");
        request.addHeader("Authorization", "Bearer " + token);
        when(tokenBlacklistService.isBlacklisted(anyString())).thenReturn(true);

        filter.doFilter(request, response, filterChain);

        assertThat(chainInvoked.get()).isTrue();
        assertThat(capturedAuthentication.get()).isNull();
        assertThat(capturedUserId.get()).isNull();
        assertThat(capturedRole.get()).isNull();
        verifyNoInteractions(userDetailsService);
        verify(tokenBlacklistService).isBlacklisted(anyString());
    }

    @Test
    @DisplayName("无 Authorization 头时不查询用户，直接放行")
    void shouldDoNothing_whenNoAuthorizationHeader() throws Exception {
        filter.doFilter(request, response, filterChain);

        assertThat(chainInvoked.get()).isTrue();
        assertThat(capturedAuthentication.get()).isNull();
        assertThat(capturedUserId.get()).isNull();
        verifyNoInteractions(userDetailsService, tokenBlacklistService);
    }

    @Test
    @DisplayName("非 Bearer 认证头不解析 token，直接放行")
    void shouldDoNothing_whenHeaderIsNotBearer() throws Exception {
        request.addHeader("Authorization", "Basic dXNlcjpwYXNz");

        filter.doFilter(request, response, filterChain);

        assertThat(chainInvoked.get()).isTrue();
        assertThat(capturedAuthentication.get()).isNull();
        verifyNoInteractions(userDetailsService, tokenBlacklistService);
    }

    @Test
    @DisplayName("非法 token 不认证且不抛异常，过滤链继续")
    void shouldNotAuthenticate_whenTokenMalformed() throws Exception {
        request.addHeader("Authorization", "Bearer not-a-valid-jwt");

        filter.doFilter(request, response, filterChain);

        assertThat(chainInvoked.get()).isTrue();
        assertThat(capturedAuthentication.get()).isNull();
        assertThat(capturedUserId.get()).isNull();
        verify(filterChain).doFilter(any(), any());
        verifyNoInteractions(userDetailsService);
    }

    @Test
    @DisplayName("签名错误的 token 不认证，过滤链继续")
    void shouldNotAuthenticate_whenSignatureInvalid() throws Exception {
        JwtTokenProvider otherProvider =
                new JwtTokenProvider("another-unit-test-secret-key-0123456789-xyz", 8);
        SysUser user = new SysUser();
        user.setId(5L);
        user.setUsername("bob");
        String foreignToken = otherProvider.generateToken(user);
        request.addHeader("Authorization", "Bearer " + foreignToken);

        filter.doFilter(request, response, filterChain);

        assertThat(chainInvoked.get()).isTrue();
        assertThat(capturedAuthentication.get()).isNull();
        verifyNoInteractions(userDetailsService);
    }

    @Test
    @DisplayName("用户被禁用（isEnabled=false）时不建立认证")
    void shouldNotAuthenticate_whenUserDisabled() throws Exception {
        String token = tokenFor(5L, "bob");
        request.addHeader("Authorization", "Bearer " + token);
        when(tokenBlacklistService.isBlacklisted(anyString())).thenReturn(false);
        when(userDetailsService.loadUserByUsername("bob")).thenReturn(
                User.withUsername("bob")
                        .password("irrelevant-hash")
                        .disabled(true)
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                        .build());

        filter.doFilter(request, response, filterChain);

        assertThat(chainInvoked.get()).isTrue();
        assertThat(capturedAuthentication.get()).isNull();
        assertThat(capturedUserId.get()).isNull();
    }

    @Test
    @DisplayName("用户不存在（UsernameNotFoundException）时清空上下文并继续过滤链")
    void shouldNotAuthenticate_whenUserNotFound() throws Exception {
        String token = tokenFor(5L, "ghost");
        request.addHeader("Authorization", "Bearer " + token);
        when(tokenBlacklistService.isBlacklisted(anyString())).thenReturn(false);
        when(userDetailsService.loadUserByUsername("ghost"))
                .thenThrow(new UsernameNotFoundException("用户不存在"));

        filter.doFilter(request, response, filterChain);

        assertThat(chainInvoked.get()).isTrue();
        assertThat(capturedAuthentication.get()).isNull();
        assertThat(capturedUserId.get()).isNull();
    }
}
