package com.enterprise.config.security;

import com.enterprise.common.context.UserContext;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 从 Authorization: Bearer &lt;jwt&gt; 解析登录态，并同步写入 SecurityContext 与 UserContext。
 *
 * <p>WO-05：token 只解析一次；若 jti 命中 Redis 黑名单（已注销），不建立认证，
 * 受保护接口由 Spring Security 统一返回 401。旧 token 无 jti 时保持兼容。</p>
 *
 * <p>注意：该类故意不加 @Component。若被 Spring Boot 注册成 Servlet Filter，
 * 会同时出现在 Security 过滤链之外，造成重复执行；实例由 SecurityConfig new 出来加入过滤链。</p>
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider tokenProvider;
    private final UserDetailsService userDetailsService;
    private final TokenBlacklistService tokenBlacklistService;

    public JwtAuthenticationFilter(JwtTokenProvider tokenProvider,
                                   UserDetailsService userDetailsService,
                                   TokenBlacklistService tokenBlacklistService) {
        this.tokenProvider = tokenProvider;
        this.userDetailsService = userDetailsService;
        this.tokenBlacklistService = tokenBlacklistService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                String token = header.substring(7);
                // 只解析一次，取 subject / uid / jti
                Claims claims = tokenProvider.parse(token);
                String jti = claims.getId();
                if (jti != null && tokenBlacklistService.isBlacklisted(jti)) {
                    // 已注销 token：不认证，继续过滤链，受保护接口自然 401
                    SecurityContextHolder.clearContext();
                    UserContext.clear();
                } else {
                    String username = claims.getSubject();
                    Long userId = claims.get("uid") instanceof Number n ? n.longValue() : null;
                    UserDetails details = userDetailsService.loadUserByUsername(username);
                    if (details.isEnabled()) {
                        UsernamePasswordAuthenticationToken authentication =
                                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
                        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(authentication);

                        boolean admin = details.getAuthorities().stream()
                                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
                        UserContext.setUserId(userId);
                        UserContext.setRole(admin ? "admin" : "employee");
                    }
                }
            } catch (JwtException | IllegalArgumentException | AuthenticationException e) {
                // 旧 token_<id>、签名错误、过期 token 等一律视为未认证；不记录 token 内容
                SecurityContextHolder.clearContext();
                UserContext.clear();
            }
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            UserContext.clear();
            SecurityContextHolder.clearContext();
        }
    }
}
