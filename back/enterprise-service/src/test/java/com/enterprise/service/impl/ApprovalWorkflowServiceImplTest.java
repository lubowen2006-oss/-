package com.enterprise.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.common.exception.BusinessException;
import com.enterprise.entity.ApprovalAction;
import com.enterprise.entity.ApprovalInstance;
import com.enterprise.entity.ApprovalTask;
import com.enterprise.entity.ApprovalTaskRow;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.entity.Reimbursement;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.ApprovalActionMapper;
import com.enterprise.mapper.ApprovalInstanceMapper;
import com.enterprise.mapper.ApprovalTaskMapper;
import com.enterprise.mapper.LeaveRequestMapper;
import com.enterprise.mapper.SysUserMapper;
import com.enterprise.service.LeaveBalanceService;
import com.enterprise.service.LeaveRequestService;
import com.enterprise.service.ReimbursementService;
import com.enterprise.service.approval.ApprovalChainFactory;
import com.enterprise.service.dto.ApprovalActResult;
import com.enterprise.service.dto.ApprovalInstanceView;
import com.enterprise.service.dto.ApprovalNode;
import com.enterprise.service.dto.ApprovalStats;
import com.enterprise.service.dto.ApprovalTaskView;
import com.enterprise.service.dto.ApprovalUserOption;
import com.enterprise.service.event.ApprovalFinalizedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WO-10A：审批工作流服务测试。
 *
 * <p>纯 Mockito，不启动 Spring、不连任何外部服务；覆盖提交校验、审批链推进、
 * 驳回终止、转交、撤销、管理员兜底、可见性与统计。</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApprovalWorkflowServiceImplTest {

    @Mock
    private ApprovalInstanceMapper approvalInstanceMapper;

    @Mock
    private ApprovalTaskMapper approvalTaskMapper;

    @Mock
    private ApprovalActionMapper approvalActionMapper;

    @Mock
    private LeaveRequestMapper leaveRequestMapper;

    @Mock
    private LeaveRequestService leaveRequestService;

    @Mock
    private ReimbursementService reimbursementService;

    @Mock
    private ApprovalChainFactory approvalChainFactory;

    @Mock
    private LeaveBalanceService leaveBalanceService;

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private ApprovalWorkflowServiceImpl workflowService;

    private SysUser zhangwei;

    @BeforeEach
    void setUp() {
        workflowService = new ApprovalWorkflowServiceImpl(approvalInstanceMapper, approvalTaskMapper,
                approvalActionMapper, leaveRequestMapper, leaveRequestService, reimbursementService,
                approvalChainFactory, leaveBalanceService, sysUserMapper, eventPublisher);

        zhangwei = new SysUser();
        zhangwei.setId(3L);
        zhangwei.setRealName("张伟");
        zhangwei.setStatus(1);
        when(sysUserMapper.selectById(3L)).thenReturn(zhangwei);

        doAnswer(invocation -> {
            ApprovalInstance instance = invocation.getArgument(0);
            if (instance.getId() == null) {
                instance.setId(900L);
            }
            return 1;
        }).when(approvalInstanceMapper).insert(any(ApprovalInstance.class));

        doAnswer(invocation -> {
            LeaveRequest leave = invocation.getArgument(0);
            if (leave.getId() == null) {
                leave.setId(100L);
            }
            return true;
        }).when(leaveRequestService).save(any(LeaveRequest.class));

        doAnswer(invocation -> {
            Reimbursement reimbursement = invocation.getArgument(0);
            if (reimbursement.getId() == null) {
                reimbursement.setId(200L);
            }
            return true;
        }).when(reimbursementService).save(any(Reimbursement.class));

        // F4：updateById 默认成功，未显式 stub 时 Mockito 默认 false 会让所有推进用例失败
        when(leaveRequestService.updateById(any(LeaveRequest.class))).thenReturn(true);
        when(reimbursementService.updateById(any(Reimbursement.class))).thenReturn(true);
    }

    private LeaveRequest leave(String type, LocalDateTime start, LocalDateTime end) {
        LeaveRequest leave = new LeaveRequest();
        leave.setUserId(3L);
        leave.setLeaveType(type);
        leave.setStartDate(start);
        leave.setEndDate(end);
        return leave;
    }

    private ApprovalInstance instance(String bizType, long bizId, int totalNodes) {
        ApprovalInstance instance = new ApprovalInstance();
        instance.setId(900L);
        instance.setBizType(bizType);
        instance.setBizId(bizId);
        instance.setApplicantId(3L);
        instance.setStatus("RUNNING");
        instance.setCurrentNode(1);
        instance.setTotalNodes(totalNodes);
        return instance;
    }

    private ApprovalTask task(long id, long instanceId, int nodeNo, long assigneeId, String status) {
        ApprovalTask task = new ApprovalTask();
        task.setId(id);
        task.setInstanceId(instanceId);
        task.setNodeNo(nodeNo);
        task.setNodeName(nodeNo == 1 ? "部门主管审批" : "人事审批");
        task.setAssigneeId(assigneeId);
        task.setAssigneeName("李明");
        task.setStatus(status);
        return task;
    }

    private void stubLeaveChain(int days, int totalNodes) {
        List<ApprovalNode> nodes = new java.util.ArrayList<>();
        for (int i = 1; i <= totalNodes; i++) {
            nodes.add(new ApprovalNode(i, i == 1 ? "部门主管审批" : "人事审批", 2L, "李明"));
        }
        when(approvalChainFactory.buildLeaveChain(3L, days)).thenReturn(nodes);
    }

    // ------------------------------------------------------------------
    // 提交
    // ------------------------------------------------------------------

    @Test
    @DisplayName("提交请假：服务端重算工作日、建 1 个实例 + N 个任务 + SUBMIT 动作")
    void shouldCreateInstanceTasksAndSubmitAction_whenSubmitLeave() {
        LeaveRequest leave = leave("事假", LocalDateTime.of(2026, 12, 28, 9, 0),
                LocalDateTime.of(2026, 12, 29, 18, 0));
        when(leaveRequestMapper.countOverlap(eq(3L), any(), any())).thenReturn(0L);
        stubLeaveChain(2, 1);

        ApprovalInstance instance = workflowService.submitLeave(leave);

        assertThat(leave.getDays()).isEqualTo(2);
        assertThat(leave.getStatus()).isEqualTo("pending");
        assertThat(leave.getApprovalNode()).isEqualTo(1);
        assertThat(leave.getApprovalTotal()).isEqualTo(1);
        assertThat(instance.getId()).isEqualTo(900L);
        assertThat(instance.getStatus()).isEqualTo("RUNNING");
        verify(leaveBalanceService).checkAvailable(3L, 2026, "事假", 2);
        verify(approvalTaskMapper).insert(any(ApprovalTask.class));
        verify(approvalActionMapper).insert(any(ApprovalAction.class));
    }

    @Test
    @DisplayName("重复提交：实例唯一键冲突转业务提示")
    void shouldRejectDuplicateInstance_whenSubmitLeaveTwice() {
        LeaveRequest leave = leave("事假", LocalDateTime.of(2026, 12, 28, 9, 0),
                LocalDateTime.of(2026, 12, 28, 18, 0));
        when(leaveRequestMapper.countOverlap(eq(3L), any(), any())).thenReturn(0L);
        stubLeaveChain(1, 1);
        when(approvalInstanceMapper.insert(any(ApprovalInstance.class)))
                .thenThrow(new DuplicateKeyException("uk_biz"));

        assertThatThrownBy(() -> workflowService.submitLeave(leave))
                .isInstanceOf(BusinessException.class)
                .hasMessage("该申请已存在审批流程");
    }

    @Test
    @DisplayName("跨年请假：400")
    void shouldRejectLeave_whenCrossYear() {
        LeaveRequest leave = leave("年假", LocalDateTime.of(2026, 12, 28, 9, 0),
                LocalDateTime.of(2027, 1, 5, 18, 0));

        assertThatThrownBy(() -> workflowService.submitLeave(leave))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请假日期不能跨年，请拆分申请");
        verify(leaveRequestService, never()).save(any());
    }

    @Test
    @DisplayName("纯周末请假：400")
    void shouldRejectLeave_whenOnlyWeekend() {
        LeaveRequest leave = leave("事假", LocalDateTime.of(2026, 12, 26, 9, 0),
                LocalDateTime.of(2026, 12, 27, 18, 0));

        assertThatThrownBy(() -> workflowService.submitLeave(leave))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请假日期必须包含工作日");
    }

    @Test
    @DisplayName("超过 15 个工作日：400")
    void shouldRejectLeave_whenMoreThanFifteenWorkdays() {
        LeaveRequest leave = leave("事假", LocalDateTime.of(2027, 2, 1, 9, 0),
                LocalDateTime.of(2027, 2, 22, 18, 0));

        assertThatThrownBy(() -> workflowService.submitLeave(leave))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请假天数不能超过15天");
    }

    @Test
    @DisplayName("日期重叠：400")
    void shouldRejectLeave_whenOverlapped() {
        LeaveRequest leave = leave("年假", LocalDateTime.of(2026, 12, 15, 9, 0),
                LocalDateTime.of(2026, 12, 16, 18, 0));
        when(leaveRequestMapper.countOverlap(eq(3L), any(), any())).thenReturn(1L);

        assertThatThrownBy(() -> workflowService.submitLeave(leave))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请假日期与已有申请重叠");
    }

    @Test
    @DisplayName("非法请假类型：400")
    void shouldRejectLeave_whenTypeInvalid() {
        LeaveRequest leave = leave("婚假", LocalDateTime.of(2026, 12, 15, 9, 0),
                LocalDateTime.of(2026, 12, 15, 18, 0));
        when(leaveRequestMapper.countOverlap(eq(3L), any(), any())).thenReturn(0L);

        assertThatThrownBy(() -> workflowService.submitLeave(leave))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("请假类型");
    }

    @Test
    @DisplayName("额度不足：提交失败")
    void shouldPropagateBalanceError_whenSubmitLeave() {
        LeaveRequest leave = leave("年假", LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 24, 18, 0));
        when(leaveRequestMapper.countOverlap(eq(3L), any(), any())).thenReturn(0L);
        org.mockito.Mockito.doThrow(new BusinessException("年假余额不足，剩余 0 天"))
                .when(leaveBalanceService).checkAvailable(3L, 2026, "年假", 3);

        assertThatThrownBy(() -> workflowService.submitLeave(leave))
                .isInstanceOf(BusinessException.class)
                .hasMessage("年假余额不足，剩余 0 天");
    }

    @Test
    @DisplayName("提交报销：按金额生成对应节点数")
    void shouldCreateReimbursementInstance_whenAmountBoundaries() {
        when(approvalChainFactory.buildReimbursementChain(3L, new BigDecimal("100")))
                .thenReturn(List.of(new ApprovalNode(1, "部门主管审批", 2L, "李明")));
        when(approvalChainFactory.buildReimbursementChain(3L, new BigDecimal("2500")))
                .thenReturn(List.of(new ApprovalNode(1, "部门主管审批", 2L, "李明"),
                        new ApprovalNode(2, "财务审批", 5L, "陈静")));
        when(approvalChainFactory.buildReimbursementChain(3L, new BigDecimal("12000")))
                .thenReturn(List.of(new ApprovalNode(1, "部门主管审批", 2L, "李明"),
                        new ApprovalNode(2, "财务审批", 5L, "陈静"),
                        new ApprovalNode(3, "总经理审批", 6L, "赵明")));

        Reimbursement small = new Reimbursement();
        small.setUserId(3L);
        small.setAmount(new BigDecimal("100"));
        Reimbursement middle = new Reimbursement();
        middle.setUserId(3L);
        middle.setAmount(new BigDecimal("2500"));
        Reimbursement large = new Reimbursement();
        large.setUserId(3L);
        large.setAmount(new BigDecimal("12000"));

        assertThat(workflowService.submitReimbursement(small).getTotalNodes()).isEqualTo(1);
        assertThat(workflowService.submitReimbursement(middle).getTotalNodes()).isEqualTo(2);
        assertThat(workflowService.submitReimbursement(large).getTotalNodes()).isEqualTo(3);
    }

    @Test
    @DisplayName("报销金额非法：0 或超过 50000")
    void shouldRejectReimbursement_whenAmountInvalid() {
        Reimbursement zero = new Reimbursement();
        zero.setUserId(3L);
        zero.setAmount(BigDecimal.ZERO);
        Reimbursement huge = new Reimbursement();
        huge.setUserId(3L);
        huge.setAmount(new BigDecimal("50000.01"));

        assertThatThrownBy(() -> workflowService.submitReimbursement(zero))
                .isInstanceOf(BusinessException.class)
                .hasMessage("金额必须大于 0");
        assertThatThrownBy(() -> workflowService.submitReimbursement(huge))
                .isInstanceOf(BusinessException.class)
                .hasMessage("报销金额不能超过50000");
    }

    // ------------------------------------------------------------------
    // 审批
    // ------------------------------------------------------------------

    @Test
    @DisplayName("中间节点通过：实例推进到下一节点并设置 24h SLA")
    void shouldAdvanceInstance_whenMiddleNodeApproved() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        ApprovalTask next = task(11L, 900L, 2, 4L, "PENDING");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);
        when(approvalTaskMapper.markActed(eq(10L), eq(2L), anyString(), any(), any())).thenReturn(1);
        when(approvalInstanceMapper.advance(900L, 1, 2)).thenReturn(1);
        when(approvalTaskMapper.selectByInstanceNode(900L, 2)).thenReturn(next);

        ApprovalActResult result = workflowService.act(10L, 2L, true, "同意");

        assertThat(result.getFinalized()).isFalse();
        assertThat(result.getInstanceStatus()).isEqualTo("RUNNING");
        assertThat(result.getBizStatus()).isEqualTo("pending");
        assertThat(result.getNextAssigneeName()).isEqualTo("李明");
        verify(approvalTaskMapper).activateNode(eq(900L), eq(2), any(LocalDateTime.class));
        verify(leaveBalanceService, never()).deduct(anyLong(), anyInt(), anyString(), anyInt());
        verify(eventPublisher, never()).publishEvent(any(ApprovalFinalizedEvent.class));
    }

    @Test
    @DisplayName("最终节点通过：业务 approved、扣额度、发终态事件")
    void shouldFinalizeAndDeduct_whenLastNodeApproved() {
        ApprovalInstance instance = instance("LEAVE", 100L, 1);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        LeaveRequest leave = leave("年假", LocalDateTime.of(2026, 12, 15, 9, 0),
                LocalDateTime.of(2026, 12, 21, 18, 0));
        leave.setId(100L);
        leave.setDays(5);
        leave.setStatus("pending");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);
        when(approvalTaskMapper.markActed(eq(10L), eq(2L), anyString(), any(), any())).thenReturn(1);
        when(approvalInstanceMapper.finish(900L, 1, "APPROVED")).thenReturn(1);
        when(leaveRequestService.getById(100L)).thenReturn(leave);

        ApprovalActResult result = workflowService.act(10L, 2L, true, "同意");

        assertThat(result.getFinalized()).isTrue();
        assertThat(result.getInstanceStatus()).isEqualTo("APPROVED");
        assertThat(result.getBizStatus()).isEqualTo("approved");
        assertThat(leave.getStatus()).isEqualTo("approved");
        verify(leaveBalanceService).deduct(3L, 2026, "年假", 5);
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(captor.capture());
        ApprovalFinalizedEvent event = (ApprovalFinalizedEvent) captor.getValue();
        assertThat(event.getBizType()).isEqualTo("LEAVE");
        assertThat(event.getStatus()).isEqualTo("approved");
    }

    @Test
    @DisplayName("驳回：实例 REJECTED、剩余任务 SKIPPED、不扣额度、发 rejected 事件")
    void shouldRejectAndSkipRemaining_whenRejected() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        LeaveRequest leave = leave("事假", LocalDateTime.of(2026, 12, 15, 9, 0),
                LocalDateTime.of(2026, 12, 16, 18, 0));
        leave.setId(100L);
        leave.setDays(2);
        leave.setStatus("pending");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);
        when(approvalTaskMapper.markActed(eq(10L), eq(2L), anyString(), any(), any())).thenReturn(1);
        when(approvalInstanceMapper.finish(900L, 1, "REJECTED")).thenReturn(1);
        when(leaveRequestService.getById(100L)).thenReturn(leave);

        ApprovalActResult result = workflowService.act(10L, 2L, false, "材料不全");

        assertThat(result.getBizStatus()).isEqualTo("rejected");
        verify(approvalTaskMapper).markActed(eq(10L), eq(2L), eq("REJECTED"), eq("材料不全"),
                any(LocalDateTime.class));
        verify(approvalTaskMapper).skipPending(900L, "流程终止");
        verify(leaveBalanceService, never()).deduct(anyLong(), anyInt(), anyString(), anyInt());
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(((ApprovalFinalizedEvent) captor.getValue()).getStatus()).isEqualTo("rejected");
    }

    @Test
    @DisplayName("驳回意见不足 2 个字：400")
    void shouldReject_whenRejectCommentTooShort() {
        ApprovalInstance instance = instance("LEAVE", 100L, 1);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);

        assertThatThrownBy(() -> workflowService.act(10L, 2L, false, "否"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("驳回意见不能少于2个字");
        verify(approvalTaskMapper, never()).markActed(anyLong(), anyLong(), anyString(), any(), any());
    }

    @Test
    @DisplayName("非当前节点任务：400")
    void shouldReject_whenTaskNotCurrentNode() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        instance.setCurrentNode(2);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);

        assertThatThrownBy(() -> workflowService.act(10L, 2L, true, "同意"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("任务已被处理，请刷新后重试");
    }

    @Test
    @DisplayName("非任务审批人：403")
    void shouldReject_whenNotAssignee() {
        ApprovalInstance instance = instance("LEAVE", 100L, 1);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);

        assertThatThrownBy(() -> workflowService.act(10L, 7L, true, "同意"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(403));
    }

    @Test
    @DisplayName("任务已被处理：400")
    void shouldReject_whenTaskAlreadyActed() {
        ApprovalInstance instance = instance("LEAVE", 100L, 1);
        ApprovalTask task = task(10L, 900L, 1, 2L, "APPROVED");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);

        assertThatThrownBy(() -> workflowService.act(10L, 2L, true, "同意"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("任务已被处理，请刷新后重试");
    }

    @Test
    @DisplayName("条件更新 0 行：并发冲突 400")
    void shouldReject_whenConditionalUpdateConflicts() {
        ApprovalInstance instance = instance("LEAVE", 100L, 1);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);
        when(approvalTaskMapper.markActed(anyLong(), anyLong(), anyString(), any(), any())).thenReturn(0);

        assertThatThrownBy(() -> workflowService.act(10L, 2L, true, "同意"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("任务已被处理，请刷新后重试");
    }

    // ------------------------------------------------------------------
    // 转交 / 撤销 / 兜底
    // ------------------------------------------------------------------

    @Test
    @DisplayName("F4：最终通过时业务 updateById 返回 false → 抛业务异常且不发终态事件")
    void shouldRollback_whenFinalBizUpdateFails() {
        ApprovalInstance instance = instance("LEAVE", 100L, 1);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        LeaveRequest leave = leave("年假", LocalDateTime.of(2026, 12, 15, 9, 0),
                LocalDateTime.of(2026, 12, 21, 18, 0));
        leave.setId(100L);
        leave.setDays(5);
        leave.setStatus("pending");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);
        when(approvalTaskMapper.markActed(eq(10L), eq(2L), anyString(), any(), any())).thenReturn(1);
        when(approvalInstanceMapper.finish(900L, 1, "APPROVED")).thenReturn(1);
        when(leaveRequestService.getById(100L)).thenReturn(leave);
        when(leaveRequestService.updateById(any(LeaveRequest.class))).thenReturn(false);

        assertThatThrownBy(() -> workflowService.act(10L, 2L, true, "同意"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("审批状态更新失败，请重试");
        verify(eventPublisher, never()).publishEvent(any(ApprovalFinalizedEvent.class));
    }

    @Test
    @DisplayName("转交成功：修改审批人并写 TRANSFER 动作")
    void shouldTransferTask_whenTargetValid() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        SysUser target = new SysUser();
        target.setId(7L);
        target.setRealName("孙丽");
        target.setStatus(1);
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);
        when(sysUserMapper.selectById(7L)).thenReturn(target);
        when(sysUserMapper.countUserPermission(7L, "approval:act")).thenReturn(1L);
        when(approvalTaskMapper.reassign(10L, 2L, 7L, "孙丽")).thenReturn(1);

        workflowService.transfer(10L, 2L, 7L, "出差，请代为审批");

        verify(approvalTaskMapper).reassign(10L, 2L, 7L, "孙丽");
        ArgumentCaptor<ApprovalAction> captor = ArgumentCaptor.forClass(ApprovalAction.class);
        verify(approvalActionMapper).insert(captor.capture());
        assertThat(captor.getValue().getAction()).isEqualTo("TRANSFER");
        assertThat(captor.getValue().getFromAssigneeId()).isEqualTo(2L);
        assertThat(captor.getValue().getToAssigneeId()).isEqualTo(7L);
    }

    @Test
    @DisplayName("F1：未来节点任务不能提前转交")
    void shouldRejectTransfer_whenTaskNotCurrentNode() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        instance.setCurrentNode(2);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);

        assertThatThrownBy(() -> workflowService.transfer(10L, 2L, 7L, "提前转交"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("只能转交当前节点任务");
        verify(approvalTaskMapper, never()).reassign(anyLong(), anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("转交给申请人：400")
    void shouldRejectTransfer_whenTargetIsApplicant() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);

        assertThatThrownBy(() -> workflowService.transfer(10L, 2L, 3L, "转交"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("不能转交给申请人");
    }

    @Test
    @DisplayName("转交给无审批权限用户：400")
    void shouldRejectTransfer_whenTargetLacksPermission() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        SysUser target = new SysUser();
        target.setId(8L);
        target.setStatus(1);
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);
        when(sysUserMapper.selectById(8L)).thenReturn(target);
        when(sysUserMapper.countUserPermission(8L, "approval:act")).thenReturn(0L);

        assertThatThrownBy(() -> workflowService.transfer(10L, 2L, 8L, "转交"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("转交对象不具备审批权限");
    }

    @Test
    @DisplayName("首节点前撤销成功：实例 CANCELLED、任务 SKIPPED、业务 cancelled")
    void shouldCancelLeave_whenBeforeFirstApproval() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        LeaveRequest leave = leave("事假", LocalDateTime.of(2026, 12, 25, 9, 0),
                LocalDateTime.of(2026, 12, 25, 18, 0));
        leave.setId(100L);
        leave.setStatus("pending");
        when(approvalInstanceMapper.selectByBiz("LEAVE", 100L)).thenReturn(instance);
        when(approvalTaskMapper.countApproved(900L)).thenReturn(0L);
        when(approvalInstanceMapper.cancel(900L)).thenReturn(1);
        when(leaveRequestService.getById(100L)).thenReturn(leave);

        workflowService.cancelLeave(100L, 3L, "临时取消");

        verify(approvalTaskMapper).skipPending(900L, "用户撤销");
        assertThat(leave.getStatus()).isEqualTo("cancelled");
    }

    @Test
    @DisplayName("已有节点通过：撤销 400")
    void shouldRejectCancel_whenNodeAlreadyApproved() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        instance.setCurrentNode(2);
        when(approvalInstanceMapper.selectByBiz("LEAVE", 100L)).thenReturn(instance);
        when(approvalTaskMapper.countApproved(900L)).thenReturn(1L);

        assertThatThrownBy(() -> workflowService.cancelLeave(100L, 3L, "取消"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("已有审批通过，不能撤销");
    }

    @Test
    @DisplayName("撤销他人申请：403")
    void shouldRejectCancel_whenNotApplicant() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        when(approvalInstanceMapper.selectByBiz("LEAVE", 100L)).thenReturn(instance);

        assertThatThrownBy(() -> workflowService.cancelLeave(100L, 7L, "取消"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(403));
    }

    @Test
    @DisplayName("管理员兜底通过：任务 SKIPPED、业务 approved、扣额度、OVERRIDE 动作")
    void shouldOverrideApprove_whenAdmin() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        LeaveRequest leave = leave("年假", LocalDateTime.of(2026, 12, 15, 9, 0),
                LocalDateTime.of(2026, 12, 18, 18, 0));
        leave.setId(100L);
        leave.setDays(4);
        leave.setStatus("pending");
        when(approvalInstanceMapper.selectByBiz("LEAVE", 100L)).thenReturn(instance);
        when(sysUserMapper.countUserPermission(1L, "approval:override")).thenReturn(1L);
        when(approvalInstanceMapper.finish(900L, 1, "APPROVED")).thenReturn(1);
        when(leaveRequestService.getById(100L)).thenReturn(leave);
        SysUser admin = new SysUser();
        admin.setId(1L);
        admin.setRealName("王芳");
        when(sysUserMapper.selectById(1L)).thenReturn(admin);

        boolean handled = workflowService.override("LEAVE", 100L, true, "管理员代审", 1L);

        assertThat(handled).isTrue();
        verify(approvalTaskMapper).skipPending(900L, "管理员兜底通过");
        verify(leaveBalanceService).deduct(3L, 2026, "年假", 4);
        ArgumentCaptor<ApprovalAction> actionCaptor = ArgumentCaptor.forClass(ApprovalAction.class);
        verify(approvalActionMapper).insert(actionCaptor.capture());
        assertThat(actionCaptor.getValue().getAction()).isEqualTo("OVERRIDE");
        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(((ApprovalFinalizedEvent) eventCaptor.getValue()).getStatus()).isEqualTo("approved");
    }

    @Test
    @DisplayName("管理员兜底驳回：不扣额度、发 rejected 事件")
    void shouldOverrideReject_whenAdmin() {
        ApprovalInstance instance = instance("REIMBURSEMENT", 200L, 2);
        Reimbursement reimbursement = new Reimbursement();
        reimbursement.setId(200L);
        reimbursement.setUserId(3L);
        reimbursement.setAmount(new BigDecimal("2500"));
        reimbursement.setStatus("pending");
        when(approvalInstanceMapper.selectByBiz("REIMBURSEMENT", 200L)).thenReturn(instance);
        when(sysUserMapper.countUserPermission(1L, "approval:override")).thenReturn(1L);
        when(approvalInstanceMapper.finish(900L, 1, "REJECTED")).thenReturn(1);
        when(reimbursementService.getById(200L)).thenReturn(reimbursement);
        SysUser admin = new SysUser();
        admin.setId(1L);
        admin.setRealName("王芳");
        when(sysUserMapper.selectById(1L)).thenReturn(admin);

        boolean handled = workflowService.override("REIMBURSEMENT", 200L, false, "票据不合规", 1L);

        assertThat(handled).isTrue();
        verify(approvalTaskMapper).skipPending(900L, "管理员兜底驳回");
        verify(leaveBalanceService, never()).deduct(anyLong(), anyInt(), anyString(), anyInt());
        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(((ApprovalFinalizedEvent) eventCaptor.getValue()).getStatus()).isEqualTo("rejected");
    }

    @Test
    @DisplayName("无审批实例：override 返回 false 走旧逻辑")
    void shouldReturnFalse_whenOverrideWithoutInstance() {
        when(approvalInstanceMapper.selectByBiz("LEAVE", 404L)).thenReturn(null);

        assertThat(workflowService.override("LEAVE", 404L, true, "同意", 1L)).isFalse();
    }

    @Test
    @DisplayName("isRunning 仅 RUNNING 实例为 true")
    void shouldReportRunningState() {
        when(approvalInstanceMapper.selectByBiz("LEAVE", 100L)).thenReturn(instance("LEAVE", 100L, 2));
        when(approvalInstanceMapper.selectByBiz("LEAVE", 101L)).thenReturn(null);

        assertThat(workflowService.isRunning("LEAVE", 100L)).isTrue();
        assertThat(workflowService.isRunning("LEAVE", 101L)).isFalse();
    }

    // ------------------------------------------------------------------
    // 查询 / 统计 / 可见性
    // ------------------------------------------------------------------

    @Test
    @DisplayName("待办列表：组装标题、摘要与 overdue")
    void shouldBuildTaskView_whenPageMyTasks() {
        ApprovalTaskRow row = new ApprovalTaskRow();
        row.setTaskId(10L);
        row.setInstanceId(900L);
        row.setNodeNo(1);
        row.setNodeName("部门主管审批");
        row.setTaskStatus("PENDING");
        row.setInstanceStatus("RUNNING");
        row.setBizType("LEAVE");
        row.setBizId(100L);
        row.setApplicantId(3L);
        row.setApplicantName("张伟");
        row.setLeaveType("事假");
        row.setLeaveDays(2);
        row.setLeaveStartDate(LocalDateTime.of(2026, 12, 28, 9, 0));
        row.setLeaveEndDate(LocalDateTime.of(2026, 12, 29, 18, 0));
        row.setDueAt(LocalDateTime.now().minusHours(1));
        Page<ApprovalTaskRow> page = new Page<>(1, 10);
        page.setRecords(List.of(row));
        page.setTotal(1);
        when(approvalTaskMapper.selectMyTasks(any(), eq(2L), any(), anyBoolean())).thenReturn(page);

        var result = workflowService.pageMyTasks(2L, "pending", 1, 10);

        assertThat(result.getTotal()).isEqualTo(1);
        ApprovalTaskView view = result.getRecords().get(0);
        assertThat(view.getTitle()).isEqualTo("事假 2 天");
        assertThat(view.getSummary()).isEqualTo("2026-12-28 至 2026-12-29 · 2 天");
        assertThat(view.getOverdue()).isTrue();
    }

    @Test
    @DisplayName("F5：已办列表返回真实 actedAt，提交时间仍为 createTime")
    void shouldExposeActedAt_whenPageDoneTasks() {
        LocalDateTime createTime = LocalDateTime.of(2026, 12, 9, 9, 30);
        LocalDateTime actedAt = LocalDateTime.of(2026, 12, 10, 15, 20);
        ApprovalTaskRow row = new ApprovalTaskRow();
        row.setTaskId(11L);
        row.setInstanceId(901L);
        row.setNodeNo(1);
        row.setNodeName("部门主管审批");
        row.setTaskStatus("APPROVED");
        row.setInstanceStatus("RUNNING");
        row.setBizType("REIMBURSEMENT");
        row.setBizId(201L);
        row.setApplicantId(3L);
        row.setApplicantName("张伟");
        row.setReimbType("办公用品");
        row.setReimbAmount(new BigDecimal("2500"));
        row.setCreateTime(createTime);
        row.setActedAt(actedAt);
        Page<ApprovalTaskRow> page = new Page<>(1, 10);
        page.setRecords(List.of(row));
        page.setTotal(1);
        when(approvalTaskMapper.selectMyTasks(any(), eq(2L), any(), anyBoolean())).thenReturn(page);

        var result = workflowService.pageMyTasks(2L, "done", 1, 10);

        ApprovalTaskView view = result.getRecords().get(0);
        assertThat(view.getActedAt()).isEqualTo(actedAt);
        assertThat(view.getCreateTime()).isEqualTo(createTime);
        assertThat(view.getTaskStatus()).isEqualTo("APPROVED");
    }

    @Test
    @DisplayName("时间线可见性：申请人可看，无关员工 403")
    void shouldCheckTimelineVisibility() {
        ApprovalInstance instance = instance("LEAVE", 100L, 1);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        LeaveRequest leave = leave("事假", LocalDateTime.of(2026, 12, 28, 9, 0),
                LocalDateTime.of(2026, 12, 29, 18, 0));
        leave.setId(100L);
        leave.setStatus("pending");
        leave.setDays(2);
        when(approvalInstanceMapper.selectByBiz("LEAVE", 100L)).thenReturn(instance);
        when(approvalTaskMapper.selectByInstance(900L)).thenReturn(List.of(task));
        when(approvalActionMapper.selectByInstance(900L)).thenReturn(List.of());
        when(leaveRequestService.getById(100L)).thenReturn(leave);

        ApprovalInstanceView view = workflowService.getInstanceView("leave", 100L, 3L, false);
        assertThat(view.getApplicantName()).isEqualTo("张伟");
        assertThat(view.getNodes()).hasSize(1);
        assertThat(view.getTitle()).isEqualTo("事假 2 天");

        assertThatThrownBy(() -> workflowService.getInstanceView("LEAVE", 100L, 99L, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(403));
    }

    @Test
    @DisplayName("统计返回待办/逾期/今日已办")
    void shouldReturnStats() {
        when(approvalTaskMapper.countPending(2L)).thenReturn(3L);
        when(approvalTaskMapper.countOverdue(eq(2L), any(LocalDateTime.class))).thenReturn(1L);
        when(approvalTaskMapper.countDoneSince(eq(2L), any(LocalDateTime.class))).thenReturn(2L);

        ApprovalStats stats = workflowService.stats(2L);

        assertThat(stats.getPending()).isEqualTo(3);
        assertThat(stats.getOverdue()).isEqualTo(1);
        assertThat(stats.getDoneToday()).isEqualTo(2);
    }

    @Test
    @DisplayName("可转交人：排除本人、申请人与当前审批人")
    void shouldExcludeSelfAndApplicant_whenListAssignees() {
        ApprovalInstance instance = instance("LEAVE", 100L, 2);
        ApprovalTask task = task(10L, 900L, 1, 2L, "PENDING");
        when(approvalTaskMapper.selectById(10L)).thenReturn(task);
        when(approvalInstanceMapper.selectById(900L)).thenReturn(instance);
        SysUser user2 = new SysUser();
        user2.setId(2L);
        user2.setRealName("李明");
        SysUser user4 = new SysUser();
        user4.setId(4L);
        user4.setRealName("刘霞");
        SysUser user5 = new SysUser();
        user5.setId(5L);
        user5.setRealName("陈静");
        SysUser user3 = new SysUser();
        user3.setId(3L);
        user3.setRealName("张伟");
        when(sysUserMapper.selectApprovalUsers()).thenReturn(List.of(user2, user3, user4, user5));

        List<ApprovalUserOption> options = workflowService.assignees(10L, 2L);

        assertThat(options).extracting(ApprovalUserOption::getId).containsExactly(4L, 5L);
        assertThat(options.get(0).getRealName()).isEqualTo("刘霞");
    }
}
