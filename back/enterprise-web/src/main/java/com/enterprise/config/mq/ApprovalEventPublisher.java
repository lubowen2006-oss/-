package com.enterprise.config.mq;

import com.enterprise.entity.LeaveRequest;
import com.enterprise.entity.Reimbursement;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * WO-07：审批事件生产者。
 *
 * <p>审批业务在主线程完成后调用；RabbitMQ 不可用时只记录 WARN，
 * 不抛出异常、不影响审批接口返回，允许该次事件丢失（不做 outbox）。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApprovalEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    /** 请假审批完成后发布事件。 */
    public void publishLeave(LeaveRequest leaveRequest, Long approverId) {
        if (leaveRequest == null || leaveRequest.getId() == null) {
            return;
        }
        String eventType = "leave." + leaveRequest.getStatus();
        publish(buildEvent(eventType, leaveRequest.getId(), leaveRequest.getUserId(), approverId,
                leaveRequest.getStatus(), leaveRequest.getApproverComment()));
    }

    /** 报销审批完成后发布事件。 */
    public void publishReimbursement(Reimbursement reimbursement, Long approverId) {
        if (reimbursement == null || reimbursement.getId() == null) {
            return;
        }
        String eventType = "reimbursement." + reimbursement.getStatus();
        publish(buildEvent(eventType, reimbursement.getId(), reimbursement.getUserId(), approverId,
                reimbursement.getStatus(), reimbursement.getApproverComment()));
    }

    private ApprovalEvent buildEvent(String eventType, Long bizId, Long applicantId, Long approverId,
                                     String status, String comment) {
        return new ApprovalEvent(
                UUID.randomUUID().toString(),
                eventType,
                bizId,
                applicantId,
                approverId,
                status,
                comment,
                LocalDateTime.now());
    }

    private void publish(ApprovalEvent event) {
        String routingKey = "approval." + event.getEventType();
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, routingKey, event);
            log.info("审批事件已发布 eventId={} eventType={} bizId={}",
                    event.getEventId(), event.getEventType(), event.getBizId());
        } catch (AmqpException e) {
            // 只记录异常类型，不打印可能包含连接信息的完整异常文本
            log.warn("审批事件发布失败 eventType={} bizId={} cause={}",
                    event.getEventType(), event.getBizId(), e.getClass().getSimpleName());
        } catch (RuntimeException e) {
            log.warn("审批事件发布异常 eventType={} bizId={} cause={}",
                    event.getEventType(), event.getBizId(), e.getClass().getSimpleName());
        }
    }
}
