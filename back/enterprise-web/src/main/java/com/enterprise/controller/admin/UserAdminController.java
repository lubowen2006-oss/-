package com.enterprise.controller.admin;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.entity.SysUser;
import com.enterprise.service.DepartmentService;
import com.enterprise.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "用户与认证", description = "登录、注册、用户查询与维护")
@PreAuthorize("hasAuthority('user:manage')")
@RestController
@RequestMapping("/api/user")
public class UserAdminController {

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private DepartmentService departmentService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    /**
     * 分页查询用户列表
     */
    @Operation(summary = "分页查询用户列表", description = "管理员专属接口；支持按用户名、角色筛选")
    @GetMapping("/list")
    public Result<?> getUserList(
            @Parameter(description = "页码", example = "1") @RequestParam(defaultValue = "1") Integer pageNum,
            @Parameter(description = "每页条数", example = "10") @RequestParam(defaultValue = "10") Integer pageSize,
            @Parameter(description = "用户名，模糊匹配") @RequestParam(required = false) String username,
            @Parameter(description = "角色：admin / employee") @RequestParam(required = false) String role) {
        IPage<SysUser> page = sysUserService.getUserPage(pageNum, pageSize, username, role);
        log.debug("分页查询用户列表 pageNum={} pageSize={} role={} total={}",
                pageNum, pageSize, role, page.getTotal());
        return Result.success(page);
    }

    /**
     * 新增用户
     */
    @Operation(summary = "新增用户", description = "管理员专属；用户名重复时返回错误")
    @PostMapping("/add")
    public Result<?> addUser(@RequestBody SysUser user) {
        SysUser existing = sysUserService.getByUsername(user.getUsername());
        if (existing != null) {
            log.warn("新增用户失败：用户名已存在 username={}", user.getUsername());
            return Result.error("用户名已存在");
        }
        if (user.getRole() == null || user.getRole().isBlank()) {
            user.setRole("employee");
        }
        user.setStatus(1);
        // 新增用户时统一写入 BCrypt 摘要，禁止明文落库
        user.setPassword(passwordEncoder.encode(user.getPassword()));
        sysUserService.save(user);
        // F1：新增用户同步写入 RBAC 角色映射，否则登录后 authorities 为空
        sysUserService.assignRole(user.getId(), user.getRole());
        departmentService.refreshEmployeeCount(user.getDepartmentId());
        log.info("新增用户成功 userId={} username={} role={}", user.getId(), user.getUsername(), user.getRole());
        return Result.success("添加成功", null);
    }

    /**
     * 删除用户
     */
    @Operation(summary = "删除用户", description = "管理员专属；逻辑删除并刷新部门人数")
    @DeleteMapping("/delete/{id}")
    public Result<?> deleteUser(@Parameter(description = "用户 ID", example = "1") @PathVariable Long id) {
        SysUser existing = sysUserService.getById(id);
        sysUserService.removeById(id);
        // F1/F5：逻辑删除用户时清理其 RBAC 角色映射，避免残留权限
        sysUserService.removeUserRoles(id);
        if (existing != null) {
            departmentService.refreshEmployeeCount(existing.getDepartmentId());
        }
        log.info("删除用户 userId={} existed={}", id, existing != null);
        return Result.success("删除成功", null);
    }
}
