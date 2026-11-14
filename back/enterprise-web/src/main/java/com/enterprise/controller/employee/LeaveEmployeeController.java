package com.enterprise.controller.employee;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.entity.ApprovalInstance;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.service.ApprovalWorkflowService;
import com.enterprise.service.LeaveRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * WO-10A：请假员工端接口（提交/撤销）。
 *
 * <p>提交走统一审批工作流：服务端校验 + 工作日月 + 额度/重叠校验 + 建审批链，
 * 业务落库与建流程在同一事务内完成。</p>
 */
@Slf4j
@Tag(name = "请假管理", description = "请假申请、审批、撤销与查询")
@PreAuthorize("hasAuthority('leave:apply')")
@RestController
@RequestMapping("/api/leave")
public class LeaveEmployeeController {

    private final LeaveRequestService leaveRequestService;

    private final ApprovalWorkflowService approvalWorkflowService;

    public LeaveEmployeeController(LeaveRequestService leaveRequestService,
                                   ApprovalWorkflowService approvalWorkflowService) {
        this.leaveRequestService = leaveRequestService;
        this.approvalWorkflowService = approvalWorkflowService;
    }

    /**
     * 提交请假申请
     */
    @Operation(summary = "提交请假申请", description = "服务端按工作日重算天数并生成审批链；成功返回 id/instanceId/totalNodes")
    @PostMapping("/apply")
    public Result<?> applyLeave(@RequestBody LeaveRequest leaveRequest) {
        if (!"admin".equals(UserContext.getRole())) {
            leaveRequest.setUserId(UserContext.getUserId());
        } else if (leaveRequest.getUserId() == null) {
            log.warn("提交请假申请失败：管理员未指定申请人");
            return Result.error("请指定申请人");
        }
        ApprovalInstance instance = approvalWorkflowService.submitLeave(leaveRequest);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", leaveRequest.getId());
        data.put("instanceId", instance.getId());
        data.put("totalNodes", instance.getTotalNodes());
        log.info("提交请假申请 leaveId={} userId={} status=pending instanceId={} nodes={}",
                leaveRequest.getId(), leaveRequest.getUserId(), instance.getId(), instance.getTotalNodes());
        return Result.success("请假申请已提交", data);
    }

    /**
     * 撤销请假
     */
    @Operation(summary = "撤销请假", description = "有审批实例按撤销规则（仅首节点前）；历史无实例数据保持原逻辑")
    @PutMapping("/cancel/{id}")
    public Result<?> cancelLeave(@Parameter(description = "请假记录 ID", example = "1") @PathVariable Long id) {
        LeaveRequest leaveRequest = leaveRequestService.getById(id);
        if (leaveRequest == null) {
            log.warn("撤销请假失败：请假记录不存在 leaveId={}", id);
            return Result.error("请假记录不存在");
        }
        Long operatorId = UserContext.getUserId();
        if (approvalWorkflowService.findByBiz("LEAVE", id) != null) {
            // 有审批实例：申请人才可撤销，且仅首节点前；不合法由 Service 抛 BusinessException
            approvalWorkflowService.cancelLeave(id, operatorId, "用户撤销");
            log.info("撤销请假（审批流程） leaveId={} userId={} status=cancelled", id, leaveRequest.getUserId());
            return Result.success("撤销成功", null);
        }

        // 历史无实例数据：保持原逻辑
        if (!"admin".equals(UserContext.getRole())
                && !operatorId.equals(leaveRequest.getUserId())) {
            log.warn("撤销请假被拒绝：无权操作他人申请 leaveId={} operatorId={} ownerId={}",
                    id, operatorId, leaveRequest.getUserId());
            return Result.error("无权撤销他人的请假申请");
        }
        if (!"pending".equals(leaveRequest.getStatus())) {
            log.warn("撤销请假失败：状态不允许 leaveId={} status={}", id, leaveRequest.getStatus());
            return Result.error("只能撤销待审批的请假");
        }
        leaveRequest.setStatus("cancelled");
        leaveRequest.setApproverComment("用户撤销");
        leaveRequestService.updateById(leaveRequest);
        log.info("撤销请假 leaveId={} userId={} status=cancelled", id, leaveRequest.getUserId());
        return Result.success("撤销成功", null);
    }
}
