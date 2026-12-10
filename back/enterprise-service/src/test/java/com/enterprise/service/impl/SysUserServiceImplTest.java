package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.SysUserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-09：用户服务纯单元测试（BCrypt 登录 / RBAC 角色 / 权限 / 清理）。
 *
 * <p>只 mock {@link SysUserMapper}，不启动 Spring、不连接数据库。</p>
 */
@ExtendWith(MockitoExtension.class)
class SysUserServiceImplTest {

    @Mock
    private SysUserMapper sysUserMapper;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private SysUserServiceImpl sysUserService;

    @BeforeAll
    static void initMybatisPlusMetadata() {
        MybatisPlusTestSupport.initTableInfo(SysUser.class);
    }

    @BeforeEach
    void setUp() {
        sysUserService = new SysUserServiceImpl(passwordEncoder);
        ReflectionTestUtils.setField(sysUserService, "baseMapper", sysUserMapper);
    }

    @AfterEach
    void tearDown() {
        com.enterprise.common.context.UserContext.clear();
    }

    private SysUser enabledUser(String rawPassword) {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setUsername("alice");
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setRole("admin");
        user.setDepartmentId(3L);
        user.setStatus(1);
        return user;
    }

    @Test
    @DisplayName("用户名/密码正确时登录成功，返回对象密码被清空")
    void shouldLoginSuccessfullyAndNullPassword_whenCredentialsMatch() {
        SysUser user = enabledUser("secret-123");
        when(sysUserMapper.selectOne(any(), eq(false))).thenReturn(user);

        SysUser result = sysUserService.login("alice", "secret-123");

        assertThat(result).isSameAs(user);
        assertThat(result.getUsername()).isEqualTo("alice");
        assertThat(result.getId()).isEqualTo(7L);
        assertThat(result.getPassword()).isNull();
        verify(sysUserMapper).selectOne(any(), eq(false));
    }

    @Test
    @DisplayName("登录查询只按 username + status=1 过滤，且不把密码放进 SQL 条件")
    void shouldQueryByUsernameAndEnabledStatus_whenLogin() {
        SysUser user = enabledUser("secret-123");
        when(sysUserMapper.selectOne(any(), eq(false))).thenReturn(user);

        sysUserService.login("alice", "secret-123");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<SysUser>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(sysUserMapper).selectOne(captor.capture(), eq(false));
        assertThat(captor.getValue()).isInstanceOf(LambdaQueryWrapper.class);
        assertThat(captor.getValue().getSqlSegment())
                .contains("username")
                .contains("status")
                .doesNotContain("password");
    }

    @Test
    @DisplayName("密码错误时登录失败返回 null，用户密码不被清空")
    void shouldReturnNull_whenPasswordMismatch() {
        SysUser user = enabledUser("right-password");
        when(sysUserMapper.selectOne(any(), eq(false))).thenReturn(user);

        SysUser result = sysUserService.login("alice", "wrong-password");

        assertThat(result).isNull();
        assertThat(user.getPassword()).isNotNull();
    }

    @Test
    @DisplayName("用户不存在时登录失败返回 null")
    void shouldReturnNull_whenUserNotFound() {
        when(sysUserMapper.selectOne(any(), eq(false))).thenReturn(null);

        assertThat(sysUserService.login("nobody", "whatever")).isNull();
    }

    @Test
    @DisplayName("密码为 null 时直接失败，不调用 BCrypt")
    void shouldReturnNull_whenPasswordIsNull() {
        SysUser user = enabledUser("right-password");
        when(sysUserMapper.selectOne(any(), eq(false))).thenReturn(user);

        assertThat(sysUserService.login("alice", null)).isNull();
    }

    @Test
    @DisplayName("assignRole(admin) 归一化为大写 ADMIN，先删后插")
    void shouldUpsertAdminRole_whenRoleIsAdmin() {
        when(sysUserMapper.deleteUserRoles(7L)).thenReturn(1);
        when(sysUserMapper.insertUserRole(7L, "ADMIN")).thenReturn(1);

        sysUserService.assignRole(7L, " admin ");

        verify(sysUserMapper).deleteUserRoles(7L);
        verify(sysUserMapper).insertUserRole(7L, "ADMIN");
    }

    @Test
    @DisplayName("assignRole 非 admin 一律回退 EMPLOYEE（含 null）")
    void shouldFallbackToEmployee_whenRoleIsNotAdmin() {
        when(sysUserMapper.deleteUserRoles(7L)).thenReturn(1);
        when(sysUserMapper.insertUserRole(7L, "EMPLOYEE")).thenReturn(1);

        sysUserService.assignRole(7L, "employee");
        sysUserService.assignRole(7L, null);

        verify(sysUserMapper, org.mockito.Mockito.times(2)).deleteUserRoles(7L);
        verify(sysUserMapper, org.mockito.Mockito.times(2)).insertUserRole(7L, "EMPLOYEE");
    }

    @Test
    @DisplayName("assignRole userId 为 null 时什么也不做")
    void shouldDoNothing_whenAssignRoleWithNullUserId() {
        sysUserService.assignRole(null, "admin");

        verifyNoInteractions(sysUserMapper);
    }

    @Test
    @DisplayName("getAuthorityCodes 组合 ROLE_ 前缀与权限码，顺序稳定")
    void shouldCombineRolePrefixAndPermissions_whenGetAuthorityCodes() {
        when(sysUserMapper.selectRoleCodes(5L)).thenReturn(List.of("ADMIN", "EMPLOYEE"));
        when(sysUserMapper.selectPermissionCodes(5L)).thenReturn(List.of("user:list", "leave:approve"));

        List<String> codes = sysUserService.getAuthorityCodes(5L);

        assertThat(codes).containsExactly(
                "ROLE_ADMIN", "ROLE_EMPLOYEE", "user:list", "leave:approve");
        verify(sysUserMapper).selectRoleCodes(5L);
        verify(sysUserMapper).selectPermissionCodes(5L);
    }

    @Test
    @DisplayName("用户没有任何角色/权限时返回空列表而不是 null")
    void shouldReturnEmptyList_whenNoAuthorities() {
        when(sysUserMapper.selectRoleCodes(5L)).thenReturn(List.of());
        when(sysUserMapper.selectPermissionCodes(5L)).thenReturn(List.of());

        assertThat(sysUserService.getAuthorityCodes(5L)).isNotNull().isEmpty();
    }

    @Test
    @DisplayName("removeUserRoles 清理角色映射")
    void shouldDeleteRoleMappings_whenRemoveUserRoles() {
        when(sysUserMapper.deleteUserRoles(7L)).thenReturn(2);

        sysUserService.removeUserRoles(7L);

        verify(sysUserMapper).deleteUserRoles(7L);
    }

    @Test
    @DisplayName("removeUserRoles userId 为 null 时不操作数据库")
    void shouldDoNothing_whenRemoveUserRolesWithNullUserId() {
        sysUserService.removeUserRoles(null);

        verifyNoInteractions(sysUserMapper);
    }

    @Test
    @DisplayName("getByUsername 命中时返回用户")
    void shouldReturnUser_whenGetByUsernameExists() {
        SysUser user = enabledUser("secret-123");
        when(sysUserMapper.selectOne(any(), eq(false))).thenReturn(user);

        assertThat(sysUserService.getByUsername("alice")).isSameAs(user);
    }

    @Test
    @DisplayName("getUserPage 返回 mapper 分页结果并透传总数")
    void shouldReturnPage_whenGetUserPage() {
        SysUser user = enabledUser("secret-123");
        Page<SysUser> page = new Page<>(1, 10);
        page.setRecords(List.of(user));
        page.setTotal(1);
        when(sysUserMapper.selectPage(any(), any())).thenReturn(page);

        var result = sysUserService.getUserPage(1, 10, "ali", "admin");

        assertThat(result.getTotal()).isEqualTo(1);
        assertThat(result.getRecords()).containsExactly(user);
        verify(sysUserMapper).selectPage(any(), any());
    }

    @Test
    @DisplayName("getUserPage 未传筛选条件时仍可查询")
    void shouldReturnPage_whenGetUserPageWithoutFilters() {
        Page<SysUser> page = new Page<>(1, 10);
        page.setRecords(List.of());
        when(sysUserMapper.selectPage(any(), any())).thenReturn(page);

        var result = sysUserService.getUserPage(1, 10, " ", null);

        assertThat(result.getRecords()).isEmpty();
        verify(sysUserMapper, never()).selectOne(any(), eq(false));
    }
}
