package com.enterprise.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.enterprise.entity.SysUser;

import java.util.List;

public interface SysUserService extends IService<SysUser> {

    /**
     * 用户登录
     */
    SysUser login(String username, String password);

    /**
     * 分页查询用户列表
     */
    IPage<SysUser> getUserPage(Integer pageNum, Integer pageSize, String username, String role);

    /**
     * 根据用户名查询用户
     */
    SysUser getByUsername(String username);

    /**
     * 查询用户的 RBAC 权限（ROLE_&lt;角色码&gt; + 权限码）；WO-05 起由 Redis 缓存。
     */
    List<String> getAuthorityCodes(Long userId);

    /**
     * 同步用户 RBAC 角色（幂等）：admin -> ADMIN，其余/为空 -> EMPLOYEE。
     */
    void assignRole(Long userId, String roleCode);

    /**
     * 清理用户 RBAC 角色映射。
     */
    void removeUserRoles(Long userId);
}
