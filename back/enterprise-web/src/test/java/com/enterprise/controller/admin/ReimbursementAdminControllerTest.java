package com.enterprise.controller.admin;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.config.mq.ApprovalEventPublisher;
import com.enterprise.entity.Reimbursement;
import com.enterprise.service.ApprovalWorkflowService;
import com.enterprise.service.ReimbursementService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-09：报销审批 Controller 纯单元测试（成功 / 非法状态 / 已审批 / 不存在 / 事件发布）。
 */
@ExtendWith(MockitoExtension.class)
class ReimbursementAdminControllerTest {

    @Mock
    private ReimbursementService reimbursementService;

    @Mock
    private ApprovalEventPublisher approvalEventPublisher;

    @Mock
    private ApprovalWorkflowService approvalWorkflowService;

    @InjectMocks
    private ReimbursementAdminController reimbursementAdminController;

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private Reimbursement reimbursement(String status) {
        Reimbursement reimbursement = new Reimbursement();
        reimbursement.setId(10L);
        reimbursement.setUserId(5L);
        reimbursement.setAmount(new BigDecimal("199.00"));
        reimbursement.setStatus(status);
        return reimbursement;
    }

    private Map<String, Object> form(String status, String comment) {
        Map<String, Object> form = new HashMap<>();
        form.put("status", status);
        form.put("approverComment", comment);
        form.put("approverId", 555L);
        return form;
    }

    @Test
    @DisplayName("approved 审批成功：更新状态、审批人取上下文、发布事件")
    void shouldApproveAndPublishEvent_whenStatusApproved() {
        Reimbursement reimbursement = reimbursement("pending");
        when(reimbursementService.getById(10L)).thenReturn(reimbursement);
        when(reimbursementService.updateById(reimbursement)).thenReturn(true);
        UserContext.setUserId(99L);

        Result<?> result = reimbursementAdminController
                .approveReimbursement(10L, form("approved", "票据合规"));

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getMessage()).isEqualTo("审批完成");
        assertThat(reimbursement.getStatus()).isEqualTo("approved");
        assertThat(reimbursement.getApproverId()).isEqualTo(99L);
        assertThat(reimbursement.getApproverComment()).isEqualTo("票据合规");
        verify(reimbursementService).updateById(reimbursement);
        verify(approvalEventPublisher).publishReimbursement(reimbursement, 99L);
    }

    @Test
    @DisplayName("rejected 审批成功并发布 rejected 事件")
    void shouldRejectAndPublishEvent_whenStatusRejected() {
        Reimbursement reimbursement = reimbursement("pending");
        when(reimbursementService.getById(10L)).thenReturn(reimbursement);
        when(reimbursementService.updateById(reimbursement)).thenReturn(true);
        UserContext.setUserId(7L);

        Result<?> result = reimbursementAdminController
                .approveReimbursement(10L, form("rejected", "缺少发票"));

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(reimbursement.getStatus()).isEqualTo("rejected");
        assertThat(reimbursement.getApproverId()).isEqualTo(7L);
        verify(approvalEventPublisher).publishReimbursement(reimbursement, 7L);
    }

    @Test
    @DisplayName("非法审批状态返回 500，不更新、不发事件")
    void shouldReturnError_whenStatusInvalid() {
        when(reimbursementService.getById(10L)).thenReturn(reimbursement("pending"));

        Result<?> result = reimbursementAdminController
                .approveReimbursement(10L, form("pending", null));

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("审批状态只能是 approved 或 rejected");
        verify(reimbursementService, never()).updateById(any());
        verifyNoInteractions(approvalEventPublisher);
    }

    @Test
    @DisplayName("重复审批已处理记录返回 500，不更新、不发事件")
    void shouldReturnError_whenAlreadyApproved() {
        when(reimbursementService.getById(10L)).thenReturn(reimbursement("rejected"));

        Result<?> result = reimbursementAdminController
                .approveReimbursement(10L, form("approved", "再批一次"));

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("该申请已审批，请勿重复操作");
        verify(reimbursementService, never()).updateById(any());
        verifyNoInteractions(approvalEventPublisher);
    }

    @Test
    @DisplayName("记录不存在返回 500，不更新、不发事件")
    void shouldReturnError_whenRecordMissing() {
        when(reimbursementService.getById(404L)).thenReturn(null);

        Result<?> result = reimbursementAdminController
                .approveReimbursement(404L, form("approved", "同意"));

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("报销记录不存在");
        verify(reimbursementService, never()).updateById(any());
        verifyNoInteractions(approvalEventPublisher);
    }

    @Test
    @DisplayName("数据库更新失败时不发布事件，接口仍返回成功")
    void shouldNotPublishEvent_whenUpdateFails() {
        Reimbursement reimbursement = reimbursement("pending");
        when(reimbursementService.getById(10L)).thenReturn(reimbursement);
        when(reimbursementService.updateById(reimbursement)).thenReturn(false);
        UserContext.setUserId(99L);

        Result<?> result = reimbursementAdminController
                .approveReimbursement(10L, form("approved", "同意"));

        assertThat(result.getCode()).isEqualTo(200);
        verify(approvalEventPublisher, never()).publishReimbursement(any(), any());
    }

    @Test
    @DisplayName("删除报销记录返回成功并调用 removeById")
    void shouldDeleteReimbursement_whenDeleteCalled() {
        Result<?> result = reimbursementAdminController.deleteReimbursement(11L);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getMessage()).isEqualTo("删除成功");
        verify(reimbursementService).removeById(11L);
    }
}
