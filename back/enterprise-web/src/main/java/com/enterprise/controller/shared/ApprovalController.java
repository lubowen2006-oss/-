package com.enterprise.controller.shared;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.common.exception.BusinessException;
import com.enterprise.service.ApprovalWorkflowService;
import com.enterprise.service.dto.ApprovalActResult;
import com.enterprise.service.dto.ApprovalBatchResult;
import com.enterprise.service.dto.ApprovalInstanceView;
import com.enterprise.service.dto.ApprovalStats;
import com.enterprise.service.dto.ApprovalTaskView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * WO-10A：审批中心接口（7 条）。
 *
 * <p>类上<b>不能</b>加 {@code @PreAuthorize}：时间线接口要允许申请人（普通员工）访问，
 * 因此按方法分别声明 {@code approval:act} / {@code isAuthenticated()}。</p>
 */
@Slf4j
@Tag(name = "审批中心", description = "待办/已办、时间线、审批、转交、批量、统计与可转交人")
@RestController
@RequestMapping("/api/approval")
public class ApprovalController {

    private final ApprovalWorkflowService approvalWorkflowService;

    public ApprovalController(ApprovalWorkflowService approvalWorkflowService) {
        this.approvalWorkflowService = approvalWorkflowService;
    }

    @Operation(summary = "我的待办/已办", description = "scope=pending/done，仅返回 assignee_id=当前用户 的任务")
    @PreAuthorize("hasAuthority('approval:act')")
    @GetMapping("/tasks")
    public Result<?> myTasks(
            @Parameter(description = "scope：pending 或 done", example = "pending")
            @RequestParam(defaultValue = "pending") String scope,
            @Parameter(description = "页码", example = "1") @RequestParam(defaultValue = "1") Integer pageNum,
            @Parameter(description = "每页条数", example = "10") @RequestParam(defaultValue = "10") Integer pageSize) {
        IPage<ApprovalTaskView> page = approvalWorkflowService.pageMyTasks(
                UserContext.getUserId(), scope, pageNum == null ? 1 : pageNum, pageSize == null ? 10 : pageSize);
        return Result.success(page);
    }

    @Operation(summary = "审批时间线", description = "申请人、该实例审批人、具备 approval:override 的管理员可见")
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/instance/{bizType}/{bizId}")
    public Result<?> instance(
            @Parameter(description = "业务类型：LEAVE / REIMBURSEMENT", example = "LEAVE")
            @PathVariable String bizType,
            @Parameter(description = "业务主键", example = "1") @PathVariable Long bizId) {
        Long viewerId = UserContext.getUserId();
        ApprovalInstanceView view = approvalWorkflowService.getInstanceView(
                bizType, bizId, viewerId, approvalWorkflowService.canOverride(viewerId));
        return Result.success(view);
    }

    @Operation(summary = "单条审批", description = "body：{approved, comment}；驳回时 comment 至少 2 个字")
    @PreAuthorize("hasAuthority('approval:act')")
    @PostMapping("/act/{taskId}")
    public Result<?> act(
            @Parameter(description = "审批任务 ID", example = "1") @PathVariable Long taskId,
            @RequestBody ActRequest request) {
        validateActRequest(request);
        ApprovalActResult result = approvalWorkflowService.act(
                taskId, UserContext.getUserId(), request.getApproved(), request.getComment());
        return Result.success("审批完成", result);
    }

    @Operation(summary = "转交", description = "body：{toUserId, comment}；只能转交给在职且具备 approval:act 的用户")
    @PreAuthorize("hasAuthority('approval:act')")
    @PostMapping("/transfer/{taskId}")
    public Result<?> transfer(
            @Parameter(description = "审批任务 ID", example = "1") @PathVariable Long taskId,
            @RequestBody TransferRequest request) {
        if (request == null || request.getToUserId() == null) {
            throw new BusinessException("请选择转交人");
        }
        approvalWorkflowService.transfer(taskId, UserContext.getUserId(),
                request.getToUserId(), request.getComment());
        return Result.success("转交成功", null);
    }

    @Operation(summary = "批量审批", description = "一次最多 50 条，逐条独立事务，允许部分成功")
    @PreAuthorize("hasAuthority('approval:act')")
    @PostMapping("/batch-act")
    public Result<?> batchAct(@RequestBody BatchActRequest request) {
        if (request == null || request.getTaskIds() == null || request.getTaskIds().isEmpty()) {
            throw new BusinessException("请选择要审批的任务");
        }
        if (request.getTaskIds().size() > 50) {
            throw new BusinessException("单次批量审批不能超过50条");
        }
        if (request.getApproved() == null) {
            throw new BusinessException("审批结果不能为空");
        }
        Long userId = UserContext.getUserId();
        ApprovalBatchResult result = new ApprovalBatchResult();
        for (Long taskId : request.getTaskIds()) {
            try {
                // 循环调用 Service 代理 Bean：每条独立事务，单条失败不影响已成功记录
                approvalWorkflowService.act(taskId, userId, request.getApproved(), request.getComment());
                result.addSuccess(taskId);
            } catch (RuntimeException e) {
                result.addFailure(taskId, e.getMessage());
            }
        }
        log.info("[approval] 批量审批 userId={} total={} success={} fail={}",
                userId, request.getTaskIds().size(), result.getSuccessCount(), result.getFailCount());
        return Result.success("批量审批完成", result);
    }

    @Operation(summary = "审批统计", description = "{pending, overdue, doneToday}")
    @PreAuthorize("hasAuthority('approval:act')")
    @GetMapping("/stats")
    public Result<?> stats() {
        ApprovalStats stats = approvalWorkflowService.stats(UserContext.getUserId());
        return Result.success(stats);
    }

    @Operation(summary = "可转交人员", description = "在职、具备 approval:act、非申请人/非本人")
    @PreAuthorize("hasAuthority('approval:act')")
    @GetMapping("/assignees")
    public Result<?> assignees(
            @Parameter(description = "审批任务 ID（可选，用于排除申请人与当前审批人）", example = "1")
            @RequestParam(required = false) Long taskId) {
        return Result.success(approvalWorkflowService.assignees(taskId, UserContext.getUserId()));
    }

    private void validateActRequest(ActRequest request) {
        if (request == null || request.getApproved() == null) {
            throw new BusinessException("审批结果不能为空");
        }
    }

    @Data
    public static class ActRequest {
        private Boolean approved;
        private String comment;
    }

    @Data
    public static class TransferRequest {
        private Long toUserId;
        private String comment;
    }

    @Data
    public static class BatchActRequest {
        private List<Long> taskIds;
        private Boolean approved;
        private String comment;
    }
}
