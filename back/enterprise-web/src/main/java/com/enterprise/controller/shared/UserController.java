package com.enterprise.controller.shared;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.config.security.JwtTokenProvider;
import com.enterprise.config.security.LoginAttemptService;
import com.enterprise.config.security.TokenBlacklistService;
import com.enterprise.entity.SysUser;
import com.enterprise.service.DepartmentService;
import com.enterprise.service.SysUserService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Tag(name = "用户与认证", description = "登录、注册、用户查询与维护")
@RestController
@RequestMapping("/api/user")
public class UserController {

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private DepartmentService departmentService;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TokenBlacklistService tokenBlacklistService;

    @Autowired
    private LoginAttemptService loginAttemptService;

    /**
     * 用户登录
     */
    @Operation(summary = "用户登录", description = "账号密码登录，成功后返回 JWT；可选 role=admin/employee 校验登录端")
    @PostMapping("/login")
    public Result<?> login(@RequestBody Map<String, String> loginForm) {
        String username = loginForm.get("username");
        String password = loginForm.get("password");
        if (username == null || password == null) {
            log.warn("用户登录参数不完整 username={}", username);
            return Result.error("用户名和密码不能为空");
        }
        // WO-05：同一用户名 5 分钟内失败 5 次后，第 6 次直接拒绝（HTTP 仍 200，body code=429）
        if (loginAttemptService.isBlocked(username)) {
            log.warn("用户登录被限流 username={}", username);
            return Result.error(429, "登录失败次数过多，请 5 分钟后再试");
        }
        SysUser user = sysUserService.login(username, password);
        if (user == null) {
            loginAttemptService.recordFailure(username);
            log.warn("用户登录失败 username={}", username);
            return Result.error("用户名或密码错误");
        }
        // 认证成功：清零失败计数
        loginAttemptService.clear(username);

        String loginRole = loginForm.get("role");
        if (loginRole != null && !loginRole.isBlank()) {
            if ("admin".equals(loginRole) && !"admin".equals(user.getRole())) {
                log.warn("用户登录角色不匹配 username={} userId={} loginRole={} actualRole={}",
                        username, user.getId(), loginRole, user.getRole());
                return Result.error("该账号不是管理员，请使用员工登录");
            }
            if ("employee".equals(loginRole) && !"employee".equals(user.getRole())) {
                log.warn("用户登录角色不匹配 username={} userId={} loginRole={} actualRole={}",
                        username, user.getId(), loginRole, user.getRole());
                return Result.error("该账号不是员工账号，请使用管理员登录");
            }
        }

        // 密码已在 Service 层置空；这里再兜一次，保证响应体绝不带密码
        user.setPassword(null);
        Map<String, Object> data = new HashMap<>();
        data.put("token", jwtTokenProvider.generateToken(user));
        data.put("user", user);
        // WO-10A：登录响应增加权限码数组（过滤 ROLE_ 前缀），供前端按权限显示菜单
        List<String> permissions = sysUserService.getAuthorityCodes(user.getId()).stream()
                .filter(code -> code != null && !code.startsWith("ROLE_"))
                .toList();
        data.put("permissions", permissions);
        log.info("用户登录成功 username={} userId={} role={}", username, user.getId(), user.getRole());
        return Result.success("登录成功", data);
    }

    /**
     * 退出登录：将当前 JWT 的 jti 加入 Redis 黑名单，同一 token 立即失效。
     */
    @Operation(summary = "退出登录", description = "将当前 JWT 的 jti 加入 Redis 黑名单，立即失效")
    @PostMapping("/logout")
    public Result<?> logout(@RequestHeader(value = "Authorization", required = false) String header) {
        Long userId = UserContext.getUserId();
        if (header == null || !header.startsWith("Bearer ")) {
            log.warn("退出登录失败：缺少 Authorization 头 userId={}", userId);
            return Result.error(401, "未登录或token无效");
        }
        String token = header.substring(7);
        try {
            Claims claims = jwtTokenProvider.parse(token);
            String jti = claims.getId();
            if (jti == null || jti.isBlank()) {
                // 旧 token 无 jti，无法撤销；不伪造撤销效果
                log.warn("退出登录：old token without jti, cannot revoke userId={}", userId);
                return Result.success("退出成功", null);
            }
            Date expiration = claims.getExpiration();
            long ttlSeconds = expiration == null
                    ? 0L : (expiration.getTime() - System.currentTimeMillis()) / 1000L;
            tokenBlacklistService.revoke(jti, ttlSeconds);
            // 只记录 userId，不记录 token / jti
            log.info("用户退出登录 userId={} ttlSeconds={}", userId, ttlSeconds);
            return Result.success("退出成功", null);
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("退出登录失败：token 无效 userId={}", userId);
            return Result.error(401, "未登录或token无效");
        }
    }

    /**
     * 用户注册（公开接口）
     */
    @Operation(summary = "用户注册", description = "公开接口，无需 token；注册后角色固定为 employee")
    @PostMapping("/register")
    public Result<?> register(@RequestBody SysUser user) {
        if (user.getUsername() == null || user.getPassword() == null) {
            return Result.error("用户名和密码不能为空");
        }
        if (user.getRealName() == null || user.getPhone() == null || user.getEmail() == null) {
            return Result.error("请填写完整的注册信息");
        }
        SysUser existing = sysUserService.getByUsername(user.getUsername());
        if (existing != null) {
            log.warn("用户注册失败：用户名已存在 username={}", user.getUsername());
            return Result.error("用户名已存在");
        }
        user.setRole("employee");
        user.setStatus(1);
        user.setPassword(passwordEncoder.encode(user.getPassword()));
        sysUserService.save(user);
        // F1：注册后同步写入 RBAC 角色映射，否则新用户登录后 authorities 为空
        sysUserService.assignRole(user.getId(), "EMPLOYEE");
        departmentService.refreshEmployeeCount(user.getDepartmentId());
        log.info("用户注册成功 userId={} username={}", user.getId(), user.getUsername());
        return Result.success("注册成功", null);
    }

    /**
     * 获取用户信息
     */
    @Operation(summary = "获取用户信息", description = "按 userId 查询用户详情；非管理员只能查询本人")
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/info")
    public Result<?> getUserInfo(@Parameter(description = "用户 ID", example = "1") @RequestParam Long userId) {
        Long currentUserId = UserContext.getUserId();
        boolean isAdmin = "admin".equals(UserContext.getRole());
        if (!isAdmin && (currentUserId == null || !currentUserId.equals(userId))) {
            log.warn("查询用户信息被拒绝：越权查询 targetUserId={} operatorId={}", userId, currentUserId);
            throw new AccessDeniedException("没有权限访问该接口");
        }
        log.debug("查询用户信息 userId={}", userId);
        SysUser user = sysUserService.getById(userId);
        if (user == null) {
            log.warn("查询用户信息失败：用户不存在 userId={}", userId);
            return Result.error("用户不存在");
        }
        user.setPassword(null);
        return Result.success(user);
    }

    /**
     * 更新用户
     */
    @Operation(summary = "更新用户", description = "管理员可修改全部字段；员工只能修改本人资料")
    @PreAuthorize("hasAuthority('profile:update')")
    @PutMapping("/update")
    public Result<?> updateUser(@RequestBody SysUser user) {
        if (user.getId() == null) {
            log.warn("更新用户失败：用户ID为空");
            return Result.error("用户ID不能为空");
        }

        Long currentUserId = UserContext.getUserId();
        String currentRole = UserContext.getRole();
        boolean isAdmin = "admin".equals(currentRole);

        if (!isAdmin && !user.getId().equals(currentUserId)) {
            log.warn("更新用户被拒绝：越权修改 userId={} operatorId={} operatorRole={}",
                    user.getId(), currentUserId, currentRole);
            throw new AccessDeniedException("没有权限修改其他用户信息");
        }

        if (!isAdmin) {
            SysUser update = new SysUser();
            update.setId(user.getId());
            update.setRealName(user.getRealName());
            update.setGender(user.getGender());
            update.setPhone(user.getPhone());
            update.setEmail(user.getEmail());
            update.setAvatar(user.getAvatar());
            sysUserService.updateById(update);
            log.info("员工更新本人资料 userId={} operatorId={}", user.getId(), currentUserId);
            return Result.success("更新成功", null);
        }

        SysUser existing = sysUserService.getById(user.getId());
        if (existing == null) {
            log.warn("更新用户失败：用户不存在 userId={}", user.getId());
            return Result.error("用户不存在");
        }
        if (user.getUsername() != null && !user.getUsername().equals(existing.getUsername())) {
            SysUser duplicate = sysUserService.getByUsername(user.getUsername());
            if (duplicate != null && !duplicate.getId().equals(user.getId())) {
                log.warn("更新用户失败：用户名已存在 userId={} username={}", user.getId(), user.getUsername());
                return Result.error("用户名已存在");
            }
        }
        // 未传密码时保留原 BCrypt 摘要；传了才重新编码，绝不回存明文
        if (user.getPassword() == null || user.getPassword().isEmpty()) {
            user.setPassword(existing.getPassword());
        } else {
            user.setPassword(passwordEncoder.encode(user.getPassword()));
        }
        Long oldDepartmentId = existing.getDepartmentId();
        sysUserService.updateById(user);
        // F1：管理员改角色时同步 sys_user_role；未传 role 时沿用原角色
        String roleCode = (user.getRole() != null && !user.getRole().isBlank())
                ? user.getRole() : existing.getRole();
        sysUserService.assignRole(user.getId(), roleCode);
        departmentService.refreshEmployeeCount(oldDepartmentId);
        departmentService.refreshEmployeeCount(user.getDepartmentId());
        log.info("更新用户成功 userId={} operatorId={} role={}", user.getId(), currentUserId, currentRole);
        return Result.success("更新成功", null);
    }

    /**
     * 修改密码
     */
    @Operation(summary = "修改密码", description = "校验原密码后更新为新密码；员工只能修改本人密码")
    @PreAuthorize("hasAuthority('profile:update')")
    @PutMapping("/password")
    public Result<?> changePassword(@RequestBody Map<String, String> form) {
        String oldPassword = form.get("oldPassword");
        String newPassword = form.get("newPassword");
        if (oldPassword == null || newPassword == null || newPassword.isBlank()) {
            return Result.error("原密码和新密码不能为空");
        }

        Long currentUserId = UserContext.getUserId();
        boolean isAdmin = "admin".equals(UserContext.getRole());
        Long userId = currentUserId;
        // 非管理员忽略 body 中的 userId，强制只能改本人密码
        if (isAdmin) {
            String bodyUserId = form.get("userId");
            if (bodyUserId != null && !bodyUserId.isBlank()) {
                try {
                    userId = Long.parseLong(bodyUserId);
                } catch (NumberFormatException e) {
                    log.warn("修改密码失败：用户ID格式不正确 operatorId={}", currentUserId);
                    return Result.error("用户ID格式不正确");
                }
            }
        }
        if (userId == null) {
            log.warn("修改密码失败：无法确定用户ID");
            return Result.error("用户ID不能为空");
        }

        SysUser user = sysUserService.getById(userId);
        if (user == null) {
            log.warn("修改密码失败：用户不存在 userId={}", userId);
            return Result.error("用户不存在");
        }
        if (!passwordEncoder.matches(oldPassword, user.getPassword())) {
            log.warn("修改密码失败：原密码错误 userId={}", userId);
            return Result.error("原密码错误");
        }

        SysUser update = new SysUser();
        update.setId(userId);
        update.setPassword(passwordEncoder.encode(newPassword));
        sysUserService.updateById(update);
        log.info("修改密码成功 userId={} operatorId={} admin={}", userId, currentUserId, isAdmin);
        return Result.success("密码修改成功", null);
    }
}
