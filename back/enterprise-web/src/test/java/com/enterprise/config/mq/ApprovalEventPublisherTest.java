package com.enterprise.config.mq;

import com.enterprise.entity.LeaveRequest;
import com.enterprise.entity.Reimbursement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * WO-09：审批事件生产者纯单元测试（routing key / 事件字段 / 发布失败不抛）。
 */
@ExtendWith(MockitoExtension.class)
class ApprovalEventPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    private ApprovalEventPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new ApprovalEventPublisher(rabbitTemplate);
    }

    private LeaveRequest leave(String status) {
        LeaveRequest leave = new LeaveRequest();
        leave.setId(10L);
        leave.setUserId(5L);
        leave.setStatus(status);
        leave.setApproverComment("同意");
        leave.setCreateTime(LocalDateTime.of(2026, 12, 10, 9, 0));
        return leave;
    }

    private Reimbursement reimbursement(String status) {
        Reimbursement reimbursement = new Reimbursement();
        reimbursement.setId(20L);
        reimbursement.setUserId(6L);
        reimbursement.setAmount(new BigDecimal("88.50"));
        reimbursement.setStatus(status);
        reimbursement.setApproverComment("票据齐全");
        return reimbursement;
    }

    @Test
    @DisplayName("请假审批按 approval.leave.approved 发布，事件字段正确")
    void shouldPublishLeaveEventWithRoutingKey_whenApproved() {
        LeaveRequest leave = leave("approved");

        publisher.publishLeave(leave, 9L);

        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(
                eq(RabbitConfig.EXCHANGE), eq("approval.leave.approved"), eventCaptor.capture());
        ApprovalEvent event = (ApprovalEvent) eventCaptor.getValue();
        assertThat(event.getEventId()).isNotBlank();
        assertThat(event.getEventType()).isEqualTo("leave.approved");
        assertThat(event.getBizId()).isEqualTo(10L);
        assertThat(event.getApplicantId()).isEqualTo(5L);
        assertThat(event.getApproverId()).isEqualTo(9L);
        assertThat(event.getStatus()).isEqualTo("approved");
        assertThat(event.getComment()).isEqualTo("同意");
        assertThat(event.getOccurredAt()).isNotNull();
    }

    @Test
    @DisplayName("请假 rejected 使用 approval.leave.rejected 路由键")
    void shouldUseRejectedRoutingKey_whenLeaveRejected() {
        publisher.publishLeave(leave("rejected"), 9L);

        verify(rabbitTemplate).convertAndSend(
                eq(RabbitConfig.EXCHANGE), eq("approval.leave.rejected"), any(Object.class));
    }

    @Test
    @DisplayName("报销审批按 approval.reimbursement.rejected 发布，事件字段正确")
    void shouldPublishReimbursementEvent_whenRejected() {
        Reimbursement reimbursement = reimbursement("rejected");

        publisher.publishReimbursement(reimbursement, 3L);

        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(
                eq(RabbitConfig.EXCHANGE), eq("approval.reimbursement.rejected"), eventCaptor.capture());
        ApprovalEvent event = (ApprovalEvent) eventCaptor.getValue();
        assertThat(event.getEventType()).isEqualTo("reimbursement.rejected");
        assertThat(event.getBizId()).isEqualTo(20L);
        assertThat(event.getApplicantId()).isEqualTo(6L);
        assertThat(event.getApproverId()).isEqualTo(3L);
        assertThat(event.getComment()).isEqualTo("票据齐全");
    }

    @Test
    @DisplayName("AmqpException 只记录 WARN，不向上抛出")
    void shouldSwallowAmqpException_whenBrokerUnavailable() {
        doThrow(new AmqpException("broker down"))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class));

        assertThatCode(() -> publisher.publishLeave(leave("approved"), 9L))
                .doesNotThrowAnyException();
        verify(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    @DisplayName("RuntimeException 同样不向上抛出")
    void shouldSwallowRuntimeException_whenPublishFails() {
        doThrow(new IllegalStateException("unexpected"))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class));

        assertThatCode(() -> publisher.publishReimbursement(reimbursement("approved"), 3L))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("实体为 null 时不发送")
    void shouldNotSend_whenEntityNull() {
        publisher.publishLeave(null, 9L);
        publisher.publishReimbursement(null, 3L);

        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    @DisplayName("业务 ID 为 null 时不发送")
    void shouldNotSend_whenIdNull() {
        LeaveRequest leave = leave("approved");
        leave.setId(null);
        Reimbursement reimbursement = reimbursement("approved");
        reimbursement.setId(null);

        publisher.publishLeave(leave, 9L);
        publisher.publishReimbursement(reimbursement, 3L);

        verifyNoInteractions(rabbitTemplate);
    }
}
