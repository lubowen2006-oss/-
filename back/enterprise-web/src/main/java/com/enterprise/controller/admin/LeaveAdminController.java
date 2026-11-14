package com.enterprise.controller.admin;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.common.exception.BusinessException;
import com.enterprise.config.mq.ApprovalEventPublisher;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.service.ApprovalWorkflowService;
import com.enterprise.service.LeaveRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * WO-10A：请假管理端接口。
 *
 * <p>有审批实例时：当前节点审批人正常推进，否则具备 approval:override 的管理员兜底；
 * 历史无实例数据保持原单级审批逻辑。</p>
 */
@Slf4j
@Tag(name = "请假管理", description = "请假申请、审批、撤销与查询")
@PreAuthorize("hasAuthority('leave:approve')")
@RestController
@RequestMapping("/api/leave")
public class LeaveAdminController {

    @Autowired
    private LeaveRequestService leaveRequestService;

    @Autowired
    private ApprovalWorkflowService approvalWorkflowService;

    @Autowired
    private ApprovalEventPublisher approvalEventPublisher;

    /**
     * 审批请假
     */
    @Operation(summary = "审批请假", description = "body 需含 status、可选 approverComment；有流程时当前审批人推进/管理员兜底，无流程走旧逻辑")
    @PutMapping("/approve/{id}")
    public Result<?> approveLeave(
            @Parameter(description = "请假记录 ID", example = "1") @PathVariable Long id,
            @RequestBody Map<String, Object> form) {
        LeaveRequest leaveRequest = leaveRequestService.getById(id);
        if (leaveRequest == null) {
            log.warn("审批请假失败：请假记录不存在 leaveId={}", id);
            return Result.error("请假记录不存在");
        }
        Object statusObj = form.get("status");
        String status = statusObj == null ? null : statusObj.toString();
        if (!"approved".equals(status) && !"rejected".equals(status)) {
            log.warn("审批请假失败：审批状态不合法 leaveId={} status={}", id, status);
            return Result.error("审批状态只能是 approved 或 rejected");
        }
        if (!"pending".equals(leaveRequest.getStatus())) {
            log.warn("审批请假失败：该申请已处理 leaveId={} currentStatus={}", id, leaveRequest.getStatus());
            return Result.error("该申请已审批，请勿重复操作");
        }
        Object commentObj = form.get("approverComment");
        String comment = commentObj == null ? null : commentObj.toString();
        // 审批人一律取当前登录用户，忽略 body 中的 approverId
        Long approverId = UserContext.getUserId();
        boolean approved = "approved".equals(status);

        if (approvalWorkflowService.findByBiz("LEAVE", id) != null) {
            if (approvalWorkflowService.tryActAsCurrentAssignee("LEAVE", id, approverId, approved, comment)) {
                return Result.success("审批完成", null);
            }
            if (approvalWorkflowService.canOverride(approverId)) {
                approvalWorkflowService.override("LEAVE", id, approved, comment, approverId);
                return Result.success("审批完成", null);
            }
            throw new BusinessException(403, "无权审批该申请");
        }

        leaveRequest.setStatus(status);
        leaveRequest.setApproverId(approverId);
        leaveRequest.setApproverComment(comment);
        boolean updated = leaveRequestService.updateById(leaveRequest);
        if (updated) {
            // WO-07：业务更新成功后异步发布审批事件；MQ 故障不影响审批返回
            approvalEventPublisher.publishLeave(leaveRequest, approverId);
        }
        log.info("审批请假 leaveId={} userId={} status={} approverId={}",
                id, leaveRequest.getUserId(), status, approverId);
        return Result.success("审批完成", null);
    }

    /**
     * 删除请假记录
     */
    @Operation(summary = "删除请假记录", description = "管理员专属；审批中的申请禁止删除")
    @DeleteMapping("/delete/{id}")
    public Result<?> deleteLeave(@Parameter(description = "请假记录 ID", example = "1") @PathVariable Long id) {
        if (approvalWorkflowService.isRunning("LEAVE", id)) {
            throw new BusinessException("审批中的申请不能删除");
        }
        leaveRequestService.removeById(id);
        log.info("删除请假记录 leaveId={}", id);
        return Result.success("删除成功", null);
    }
}
