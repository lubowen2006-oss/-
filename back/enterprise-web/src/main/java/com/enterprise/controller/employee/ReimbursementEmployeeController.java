package com.enterprise.controller.employee;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.entity.ApprovalInstance;
import com.enterprise.entity.Reimbursement;
import com.enterprise.service.ApprovalWorkflowService;
import com.enterprise.service.ReimbursementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * WO-10A：报销员工端接口（提交）。
 */
@Slf4j
@Tag(name = "报销管理", description = "报销申请、审批与查询")
@PreAuthorize("hasAuthority('reimbursement:apply')")
@RestController
@RequestMapping("/api/reimbursement")
public class ReimbursementEmployeeController {

    private final ReimbursementService reimbursementService;

    private final ApprovalWorkflowService approvalWorkflowService;

    public ReimbursementEmployeeController(ReimbursementService reimbursementService,
                                           ApprovalWorkflowService approvalWorkflowService) {
        this.reimbursementService = reimbursementService;
        this.approvalWorkflowService = approvalWorkflowService;
    }

    /**
     * 提交报销申请
     */
    @Operation(summary = "提交报销申请", description = "金额 0–50000；服务端生成审批链，成功返回 id/instanceId/totalNodes")
    @PostMapping("/add")
    public Result<?> addReimbursement(@RequestBody Reimbursement reimbursement) {
        if (!"admin".equals(UserContext.getRole())) {
            reimbursement.setUserId(UserContext.getUserId());
        } else if (reimbursement.getUserId() == null) {
            log.warn("提交报销申请失败：管理员未指定申请人");
            return Result.error("请指定申请人");
        }
        ApprovalInstance instance = approvalWorkflowService.submitReimbursement(reimbursement);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", reimbursement.getId());
        data.put("instanceId", instance.getId());
        data.put("totalNodes", instance.getTotalNodes());
        log.info("提交报销申请 reimbursementId={} userId={} status=pending instanceId={} nodes={}",
                reimbursement.getId(), reimbursement.getUserId(), instance.getId(), instance.getTotalNodes());
        return Result.success("报销申请已提交", data);
    }
}
