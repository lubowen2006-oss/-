package com.enterprise.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.entity.ApprovalInstance;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.entity.Reimbursement;
import com.enterprise.service.dto.ApprovalActResult;
import com.enterprise.service.dto.ApprovalInstanceView;
import com.enterprise.service.dto.ApprovalStats;
import com.enterprise.service.dto.ApprovalTaskView;
import com.enterprise.service.dto.ApprovalUserOption;

import java.util.List;

/**
 * WO-10A：统一审批工作流服务。
 */
public interface ApprovalWorkflowService {

    /** 提交请假：校验 + 建流程（业务落库与建流程同一事务）。 */
    ApprovalInstance submitLeave(LeaveRequest leaveRequest);

    /** 提交报销：校验 + 建流程（业务落库与建流程同一事务）。 */
    ApprovalInstance submitReimbursement(Reimbursement reimbursement);

    /** 按业务查审批实例，不存在返回 null（历史数据走旧逻辑）。 */
    ApprovalInstance findByBiz(String bizType, Long bizId);

    /** 我的待办/已办。 */
    IPage<ApprovalTaskView> pageMyTasks(Long userId, String scope, int pageNum, int pageSize);

    /** 时间线视图（服务层做可见性校验）。 */
    ApprovalInstanceView getInstanceView(String bizType, Long bizId, Long viewerId, boolean canOverride);

    /** 单条审批。 */
    ApprovalActResult act(Long taskId, Long userId, boolean approved, String comment);

    /** 转交。 */
    void transfer(Long taskId, Long userId, Long toUserId, String comment);

    /** 撤销请假（仅首节点前）。 */
    void cancelLeave(Long leaveId, Long userId, String comment);

    /**
     * 管理员兜底终审（旧接口）。
     *
     * @return false 表示无审批实例，调用方走旧逻辑
     */
    boolean override(String bizType, Long bizId, boolean approved, String comment, Long adminId);

    /** 待办/逾期/今日已办统计。 */
    ApprovalStats stats(Long userId);

    /** 可转交人员。 */
    List<ApprovalUserOption> assignees(Long taskId, Long userId);

    /** 业务是否处于审批中（删除守卫）。 */
    boolean isRunning(String bizType, Long bizId);

    /**
     * 旧审批接口：若当前用户正是当前节点审批人则推进并返回 true；
     * 否则返回 false，由调用方决定兜底或 403。
     */
    boolean tryActAsCurrentAssignee(String bizType, Long bizId, Long userId, boolean approved, String comment);

    /** 是否具备 approval:override。 */
    boolean canOverride(Long userId);
}
