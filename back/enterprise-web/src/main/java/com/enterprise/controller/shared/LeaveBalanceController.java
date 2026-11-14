package com.enterprise.controller.shared;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.common.exception.BusinessException;
import com.enterprise.service.LeaveBalanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * WO-10A：本人年度假期额度（1 条新接口）。
 */
@Tag(name = "假期额度", description = "本人年度年假/病假/事假额度")
@RestController
@RequestMapping("/api/leave")
public class LeaveBalanceController {

    private final LeaveBalanceService leaveBalanceService;

    public LeaveBalanceController(LeaveBalanceService leaveBalanceService) {
        this.leaveBalanceService = leaveBalanceService;
    }

    @Operation(summary = "本人年度假期额度", description = "year 可选，默认当前年；结果缓存 30 分钟")
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/balance")
    public Result<?> balance(
            @Parameter(description = "年度，默认当前年", example = "2026")
            @RequestParam(required = false) Integer year) {
        int targetYear = year == null ? LocalDate.now().getYear() : year;
        // F2：先取用户 ID，避免 @Cacheable SpEL #userId.toString() 在 null 时 NPE 返回 500
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(403, "未登录或用户信息缺失");
        }
        return Result.success(leaveBalanceService.getBalances(userId, targetYear));
    }
}
