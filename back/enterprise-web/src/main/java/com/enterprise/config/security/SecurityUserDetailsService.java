package com.enterprise.config.security;

import com.enterprise.entity.SysUser;
import com.enterprise.mapper.SysUserMapper;
import com.enterprise.service.SysUserService;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 由数据库加载用户及其 RBAC 权限：
 * 角色写成 ROLE_&lt;CODE&gt;，权限写成 &lt;code&gt;，供 hasRole/hasAuthority 使用。
 *
 * <p>WO-05：用户本身仍按用户名查库（禁用/删除即时生效）；
 * 角色与权限码改由 {@link SysUserService#getAuthorityCodes(Long)} 提供并走 Redis 缓存。</p>
 */
@Service
public class SecurityUserDetailsService implements UserDetailsService {

    private final SysUserService sysUserService;

    public SecurityUserDetailsService(SysUserService sysUserService) {
        this.sysUserService = sysUserService;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        SysUser user = sysUserService.getByUsername(username);
        if (user == null) {
            throw new UsernameNotFoundException("用户不存在");
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new DisabledException("账号已禁用");
        }
        List<GrantedAuthority> authorities = new ArrayList<>();
        sysUserService.getAuthorityCodes(user.getId())
                .forEach(code -> authorities.add(new SimpleGrantedAuthority(code)));
        return User.withUsername(user.getUsername())
                .password(user.getPassword())
                .authorities(authorities)
                .build();
    }
}
