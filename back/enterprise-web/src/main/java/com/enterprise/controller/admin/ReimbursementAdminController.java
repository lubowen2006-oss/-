package com.enterprise.controller.admin;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.common.exception.BusinessException;
import com.enterprise.config.mq.ApprovalEventPublisher;
import com.enterprise.entity.Reimbursement;
import com.enterprise.service.ApprovalWorkflowService;
import com.enterprise.service.ReimbursementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * WO-10A：报销管理端接口。
 *
 * <p>有审批实例时：当前节点审批人正常推进，否则具备 approval:override 的管理员兜底；
 * 历史无实例数据保持原单级审批逻辑。</p>
 */
@Slf4j
@Tag(name = "报销管理", description = "报销申请、审批与查询")
@PreAuthorize("hasAuthority('reimbursement:approve')")
@RestController
@RequestMapping("/api/reimbursement")
public class ReimbursementAdminController {

    @Autowired
    private ReimbursementService reimbursementService;

    @Autowired
    private ApprovalWorkflowService approvalWorkflowService;

    @Autowired
    private ApprovalEventPublisher approvalEventPublisher;

    /**
     * 审批报销
     */
    @Operation(summary = "审批报销", description = "body 需含 status、可选 approverComment；有流程时当前审批人推进/管理员兜底，无流程走旧逻辑")
    @PutMapping("/approve/{id}")
    public Result<?> approveReimbursement(
            @Parameter(description = "报销记录 ID", example = "1") @PathVariable Long id,
            @RequestBody Map<String, Object> form) {
        Reimbursement reimbursement = reimbursementService.getById(id);
        if (reimbursement == null) {
            log.warn("审批报销失败：报销记录不存在 reimbursementId={}", id);
            return Result.error("报销记录不存在");
        }
        Object statusObj = form.get("status");
        String status = statusObj == null ? null : statusObj.toString();
        if (!"approved".equals(status) && !"rejected".equals(status)) {
            log.warn("审批报销失败：审批状态不合法 reimbursementId={} status={}", id, status);
            return Result.error("审批状态只能是 approved 或 rejected");
        }
        if (!"pending".equals(reimbursement.getStatus())) {
            log.warn("审批报销失败：该申请已处理 reimbursementId={} currentStatus={}", id, reimbursement.getStatus());
            return Result.error("该申请已审批，请勿重复操作");
        }
        Object commentObj = form.get("approverComment");
        String comment = commentObj == null ? null : commentObj.toString();
        // 审批人一律取当前登录用户，忽略 body 中的 approverId
        Long approverId = UserContext.getUserId();
        boolean approved = "approved".equals(status);

        if (approvalWorkflowService.findByBiz("REIMBURSEMENT", id) != null) {
            if (approvalWorkflowService.tryActAsCurrentAssignee(
                    "REIMBURSEMENT", id, approverId, approved, comment)) {
                return Result.success("审批完成", null);
            }
            if (approvalWorkflowService.canOverride(approverId)) {
                approvalWorkflowService.override("REIMBURSEMENT", id, approved, comment, approverId);
                return Result.success("审批完成", null);
            }
            throw new BusinessException(403, "无权审批该申请");
        }

        reimbursement.setStatus(status);
        reimbursement.setApproverId(approverId);
        reimbursement.setApproverComment(comment);
        boolean updated = reimbursementService.updateById(reimbursement);
        if (updated) {
            // WO-07：业务更新成功后异步发布审批事件；MQ 故障不影响审批返回
            approvalEventPublisher.publishReimbursement(reimbursement, approverId);
        }
        log.info("审批报销 reimbursementId={} userId={} status={} approverId={}",
                id, reimbursement.getUserId(), status, approverId);
        return Result.success("审批完成", null);
    }

    /**
     * 删除报销记录
     */
    @Operation(summary = "删除报销记录", description = "管理员专属；审批中的申请禁止删除")
    @DeleteMapping("/delete/{id}")
    public Result<?> deleteReimbursement(@Parameter(description = "报销记录 ID", example = "1") @PathVariable Long id) {
        if (approvalWorkflowService.isRunning("REIMBURSEMENT", id)) {
            throw new BusinessException("审批中的申请不能删除");
        }
        reimbursementService.removeById(id);
        log.info("删除报销记录 reimbursementId={}", id);
        return Result.success("删除成功", null);
    }
}
