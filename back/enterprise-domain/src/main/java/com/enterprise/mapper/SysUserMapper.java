package com.enterprise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.entity.SysUser;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    /**
     * 查询用户拥有的角色编码（RBAC）。
     */
    @Select("SELECT r.code FROM sys_role r " +
            "JOIN sys_user_role ur ON r.id = ur.role_id " +
            "WHERE ur.user_id = #{userId} AND r.deleted = 0")
    List<String> selectRoleCodes(@Param("userId") Long userId);

    /**
     * 查询用户通过角色获得的权限编码（RBAC）。
     */
    @Select("SELECT DISTINCT p.code FROM sys_permission p " +
            "JOIN sys_role_permission rp ON p.id = rp.permission_id " +
            "JOIN sys_user_role ur ON rp.role_id = ur.role_id " +
            "WHERE ur.user_id = #{userId} AND p.deleted = 0")
    List<String> selectPermissionCodes(@Param("userId") Long userId);

    /**
     * 清空用户的 RBAC 角色映射（幂等写入前先删）。
     */
    @Delete("DELETE FROM sys_user_role WHERE user_id = #{userId}")
    int deleteUserRoles(@Param("userId") Long userId);

    /**
     * 按角色编码写入用户角色映射；角色不存在时插入 0 行，由调用方回退为 EMPLOYEE。
     */
    @Insert("INSERT INTO sys_user_role (user_id, role_id) " +
            "SELECT #{userId}, id FROM sys_role WHERE code = #{roleCode} AND deleted = 0")
    int insertUserRole(@Param("userId") Long userId, @Param("roleCode") String roleCode);

    /**
     * WO-10A：按角色编码取第一个在职用户（审批人解析用）。
     */
    @Select("SELECT u.* FROM sys_user u " +
            "JOIN sys_user_role ur ON ur.user_id = u.id " +
            "JOIN sys_role r ON r.id = ur.role_id " +
            "WHERE r.code = #{roleCode} AND r.deleted = 0 AND u.status = 1 AND u.deleted = 0 " +
            "ORDER BY u.id LIMIT 1")
    SysUser selectFirstActiveUserByRoleCode(@Param("roleCode") String roleCode);

    /**
     * WO-10A：具备 approval:act 权限的在职用户（只查 id/real_name/position 列）。
     */
    @Select("SELECT DISTINCT u.id, u.real_name AS realName, u.position FROM sys_user u " +
            "JOIN sys_user_role ur ON ur.user_id = u.id " +
            "JOIN sys_role_permission rp ON rp.role_id = ur.role_id " +
            "JOIN sys_permission p ON p.id = rp.permission_id " +
            "WHERE p.code = 'approval:act' AND p.deleted = 0 " +
            "AND u.status = 1 AND u.deleted = 0 ORDER BY u.id")
    List<SysUser> selectApprovalUsers();

    /**
     * WO-10A：统计用户是否具备某权限码（审批/兜底判断用，直接查库避免缓存过期）。
     */
    @Select("SELECT COUNT(*) FROM sys_permission p " +
            "JOIN sys_role_permission rp ON rp.permission_id = p.id " +
            "JOIN sys_user_role ur ON ur.role_id = rp.role_id " +
            "WHERE ur.user_id = #{userId} AND p.code = #{code} AND p.deleted = 0")
    long countUserPermission(@Param("userId") Long userId, @Param("code") String code);
}
