package com.enterprise.listener;

import com.enterprise.config.mq.ApprovalEventPublisher;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.entity.Reimbursement;
import com.enterprise.service.LeaveRequestService;
import com.enterprise.service.ReimbursementService;
import com.enterprise.service.event.ApprovalFinalizedEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WO-10A：审批终态监听器测试（AFTER_COMMIT 转 MQ，异常不外抛）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApprovalFinalizedListenerTest {

    @Mock
    private LeaveRequestService leaveRequestService;

    @Mock
    private ReimbursementService reimbursementService;

    @Mock
    private ApprovalEventPublisher approvalEventPublisher;

    @InjectMocks
    private ApprovalFinalizedListener listener;

    @Test
    @DisplayName("LEAVE：发布请假审批事件")
    void shouldPublishLeaveEvent() {
        LeaveRequest leave = new LeaveRequest();
        leave.setId(100L);
        when(leaveRequestService.getById(100L)).thenReturn(leave);

        listener.onApprovalFinalized(new ApprovalFinalizedEvent(
                "LEAVE", 100L, 3L, 2L, "approved", "同意"));

        verify(approvalEventPublisher).publishLeave(leave, 2L);
        verify(approvalEventPublisher, never()).publishReimbursement(any(), anyLong());
    }

    @Test
    @DisplayName("REIMBURSEMENT：发布报销审批事件")
    void shouldPublishReimbursementEvent() {
        Reimbursement reimbursement = new Reimbursement();
        reimbursement.setId(200L);
        when(reimbursementService.getById(200L)).thenReturn(reimbursement);

        listener.onApprovalFinalized(new ApprovalFinalizedEvent(
                "REIMBURSEMENT", 200L, 3L, 5L, "rejected", "票据不合规"));

        verify(approvalEventPublisher).publishReimbursement(reimbursement, 5L);
        verify(approvalEventPublisher, never()).publishLeave(any(), anyLong());
    }

    @Test
    @DisplayName("业务记录不存在：只 WARN，不抛异常、不发事件")
    void shouldSkip_whenBizRecordMissing() {
        when(leaveRequestService.getById(404L)).thenReturn(null);

        assertThatCode(() -> listener.onApprovalFinalized(new ApprovalFinalizedEvent(
                "LEAVE", 404L, 3L, 2L, "approved", null)))
                .doesNotThrowAnyException();

        verify(approvalEventPublisher, never()).publishLeave(any(), anyLong());
    }

    @Test
    @DisplayName("发布异常被吞掉，不影响审批主流程")
    void shouldSwallowPublisherException() {
        LeaveRequest leave = new LeaveRequest();
        leave.setId(100L);
        when(leaveRequestService.getById(100L)).thenReturn(leave);
        doThrow(new RuntimeException("mq down"))
                .when(approvalEventPublisher).publishLeave(any(), anyLong());

        assertThatCode(() -> listener.onApprovalFinalized(new ApprovalFinalizedEvent(
                "LEAVE", 100L, 3L, 2L, "rejected", "不同意")))
                .doesNotThrowAnyException();
    }
}
