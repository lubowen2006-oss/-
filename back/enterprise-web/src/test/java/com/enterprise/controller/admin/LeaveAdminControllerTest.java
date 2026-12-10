package com.enterprise.controller.admin;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.config.mq.ApprovalEventPublisher;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.service.ApprovalWorkflowService;
import com.enterprise.service.LeaveRequestService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-09：请假审批 Controller 纯单元测试（成功 / 非法状态 / 已审批 / 不存在 / 事件发布）。
 */
@ExtendWith(MockitoExtension.class)
class LeaveAdminControllerTest {

    @Mock
    private LeaveRequestService leaveRequestService;

    @Mock
    private ApprovalEventPublisher approvalEventPublisher;

    @Mock
    private ApprovalWorkflowService approvalWorkflowService;

    @InjectMocks
    private LeaveAdminController leaveAdminController;

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private LeaveRequest leave(String status) {
        LeaveRequest leave = new LeaveRequest();
        leave.setId(1L);
        leave.setUserId(5L);
        leave.setStatus(status);
        return leave;
    }

    private Map<String, Object> form(String status, String comment) {
        Map<String, Object> form = new HashMap<>();
        form.put("status", status);
        form.put("approverComment", comment);
        // body 中的 approverId 应被忽略，审批人只取登录上下文
        form.put("approverId", 555L);
        return form;
    }

    @Test
    @DisplayName("approved 审批成功：更新状态、审批人取上下文、发布事件")
    void shouldApproveAndPublishEvent_whenStatusApproved() {
        LeaveRequest leave = leave("pending");
        when(leaveRequestService.getById(1L)).thenReturn(leave);
        when(leaveRequestService.updateById(leave)).thenReturn(true);
        UserContext.setUserId(99L);

        Result<?> result = leaveAdminController.approveLeave(1L, form("approved", "同意"));

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getMessage()).isEqualTo("审批完成");
        assertThat(result.getData()).isNull();
        assertThat(leave.getStatus()).isEqualTo("approved");
        assertThat(leave.getApproverId()).isEqualTo(99L);
        assertThat(leave.getApproverComment()).isEqualTo("同意");
        verify(leaveRequestService).updateById(leave);
        verify(approvalEventPublisher).publishLeave(leave, 99L);
    }

    @Test
    @DisplayName("rejected 审批成功并发布 rejected 事件")
    void shouldRejectAndPublishEvent_whenStatusRejected() {
        LeaveRequest leave = leave("pending");
        when(leaveRequestService.getById(2L)).thenReturn(leave);
        when(leaveRequestService.updateById(leave)).thenReturn(true);
        UserContext.setUserId(7L);

        Result<?> result = leaveAdminController.approveLeave(2L, form("rejected", "材料不全"));

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(leave.getStatus()).isEqualTo("rejected");
        assertThat(leave.getApproverId()).isEqualTo(7L);
        assertThat(leave.getApproverComment()).isEqualTo("材料不全");
        verify(approvalEventPublisher).publishLeave(leave, 7L);
    }

    @Test
    @DisplayName("非法审批状态返回 500，不更新、不发事件")
    void shouldReturnError_whenStatusInvalid() {
        when(leaveRequestService.getById(1L)).thenReturn(leave("pending"));

        Result<?> result = leaveAdminController.approveLeave(1L, form("cancelled", null));

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("审批状态只能是 approved 或 rejected");
        verify(leaveRequestService, never()).updateById(org.mockito.ArgumentMatchers.any());
        verifyNoInteractions(approvalEventPublisher);
    }

    @Test
    @DisplayName("缺少 status 字段按非法状态处理")
    void shouldReturnError_whenStatusMissing() {
        when(leaveRequestService.getById(1L)).thenReturn(leave("pending"));

        Result<?> result = leaveAdminController.approveLeave(1L, new HashMap<>());

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("审批状态只能是 approved 或 rejected");
        verifyNoInteractions(approvalEventPublisher);
    }

    @Test
    @DisplayName("重复审批已处理记录返回 500，不更新、不发事件")
    void shouldReturnError_whenAlreadyApproved() {
        when(leaveRequestService.getById(1L)).thenReturn(leave("approved"));

        Result<?> result = leaveAdminController.approveLeave(1L, form("approved", "再次同意"));

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("该申请已审批，请勿重复操作");
        verify(leaveRequestService, never()).updateById(org.mockito.ArgumentMatchers.any());
        verifyNoInteractions(approvalEventPublisher);
    }

    @Test
    @DisplayName("记录不存在返回 500，不更新、不发事件")
    void shouldReturnError_whenRecordMissing() {
        when(leaveRequestService.getById(404L)).thenReturn(null);

        Result<?> result = leaveAdminController.approveLeave(404L, form("approved", "同意"));

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("请假记录不存在");
        verify(leaveRequestService, never()).updateById(org.mockito.ArgumentMatchers.any());
        verifyNoInteractions(approvalEventPublisher);
    }

    @Test
    @DisplayName("数据库更新失败时不发布事件，接口仍返回成功")
    void shouldNotPublishEvent_whenUpdateFails() {
        LeaveRequest leave = leave("pending");
        when(leaveRequestService.getById(1L)).thenReturn(leave);
        when(leaveRequestService.updateById(leave)).thenReturn(false);
        UserContext.setUserId(99L);

        Result<?> result = leaveAdminController.approveLeave(1L, form("approved", "同意"));

        assertThat(result.getCode()).isEqualTo(200);
        verify(approvalEventPublisher, never())
                .publishLeave(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("删除请假记录返回成功并调用 removeById")
    void shouldDeleteLeave_whenDeleteCalled() {
        Result<?> result = leaveAdminController.deleteLeave(8L);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getMessage()).isEqualTo("删除成功");
        verify(leaveRequestService).removeById(8L);
    }
}
