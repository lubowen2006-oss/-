package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.SysUserMapper;
import com.enterprise.service.SysUserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements SysUserService {

    private final PasswordEncoder passwordEncoder;

    public SysUserServiceImpl(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public SysUser login(String username, String password) {
        // 只按用户名 + 状态查库，密码用 BCrypt 摘要比对，SQL 条件中不再出现密码
        SysUser user = getOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username)
                .eq(SysUser::getStatus, 1), false);
        if (user == null || password == null
                || !passwordEncoder.matches(password, user.getPassword())) {
            log.warn("用户登录认证失败 username={}", username);
            return null;
        }
        user.setPassword(null);
        log.info("用户登录认证成功 username={} userId={} role={}", username, user.getId(), user.getRole());
        return user;
    }

    @Override
    public IPage<SysUser> getUserPage(Integer pageNum, Integer pageSize, String username, String role) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(username)) {
            wrapper.like(SysUser::getUsername, username);
        }
        if (StringUtils.hasText(role)) {
            wrapper.eq(SysUser::getRole, role);
        }
        wrapper.orderByDesc(SysUser::getCreateTime);
        Page<SysUser> page = new Page<>(pageNum, pageSize);
        IPage<SysUser> result = page(page, wrapper);
        log.debug("查询用户分页 pageNum={} pageSize={} total={}", pageNum, pageSize, result.getTotal());
        return result;
    }

    @Override
    public SysUser getByUsername(String username) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysUser::getUsername, username);
        return getOne(wrapper, false);
    }

    /**
     * 用户 RBAC 权限：ROLE_&lt;角色码&gt; + 权限码。缓存 30 分钟，key=ent:cache:userAuthorities:{userId}。
     * 返回可序列化的 ArrayList。
     */
    @Override
    @Cacheable(cacheNames = "userAuthorities", key = "#userId.toString()")
    public List<String> getAuthorityCodes(Long userId) {
        log.debug("[cache-miss] userAuthorities userId={}", userId);
        List<String> codes = new ArrayList<>();
        baseMapper.selectRoleCodes(userId)
                .forEach(code -> codes.add("ROLE_" + code));
        codes.addAll(baseMapper.selectPermissionCodes(userId));
        return codes;
    }

    @Override
    @CacheEvict(cacheNames = "userAuthorities", key = "#userId != null ? #userId.toString() : 'null'")
    public void assignRole(Long userId, String roleCode) {
        if (userId == null) {
            return;
        }
        String code = (roleCode != null && "admin".equalsIgnoreCase(roleCode.trim()))
                ? "ADMIN" : "EMPLOYEE";
        baseMapper.deleteUserRoles(userId);
        int inserted = baseMapper.insertUserRole(userId, code);
        log.info("同步用户角色 userId={} role={} inserted={}", userId, code, inserted);
    }

    @Override
    @CacheEvict(cacheNames = "userAuthorities", key = "#userId != null ? #userId.toString() : 'null'")
    public void removeUserRoles(Long userId) {
        if (userId == null) {
            return;
        }
        int deleted = baseMapper.deleteUserRoles(userId);
        log.info("清理用户角色 userId={} deleted={}", userId, deleted);
    }
}
