package com.enterprise.config.mq;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.enterprise.entity.SysAuditEvent;
import com.enterprise.mapper.SysAuditEventMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * WO-07：审批审计消费者。
 *
 * <ul>
 *   <li>eventId 唯一 + 先查后插 + 唯一键冲突兜底，保证 at-least-once 下的幂等；</li>
 *   <li>非法事件/JSON 抛 {@link AmqpRejectAndDontRequeueException}，经 DLX 进入 DLQ；</li>
 *   <li>其它数据库异常抛出，listener retry（max-attempts=2）后拒绝并进入 DLQ；</li>
 *   <li>日志只记录 eventId/eventType/bizId，不打印 comment/payload 全文。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApprovalAuditConsumer {

    private static final Set<String> ALLOWED_EVENT_TYPES = Set.of(
            "leave.approved",
            "leave.rejected",
            "reimbursement.approved",
            "reimbursement.rejected");

    private final SysAuditEventMapper sysAuditEventMapper;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = RabbitConfig.AUDIT_QUEUE)
    public void onApproval(ApprovalEvent event) {
        if (!isValid(event)) {
            log.warn("非法审批事件，拒绝并进入死信队列");
            throw new AmqpRejectAndDontRequeueException("非法审批事件");
        }

        Long existing = sysAuditEventMapper.selectCount(new LambdaQueryWrapper<SysAuditEvent>()
                .eq(SysAuditEvent::getEventId, event.getEventId()));
        if (existing != null && existing > 0) {
            log.info("重复审批事件，忽略 eventId={} eventType={} bizId={}",
                    event.getEventId(), event.getEventType(), event.getBizId());
            return;
        }

        SysAuditEvent auditEvent = new SysAuditEvent();
        auditEvent.setEventId(event.getEventId());
        auditEvent.setEventType(event.getEventType());
        auditEvent.setBizId(event.getBizId());
        auditEvent.setApplicantId(event.getApplicantId());
        auditEvent.setApproverId(event.getApproverId());
        auditEvent.setStatus(event.getStatus());
        try {
            auditEvent.setPayload(objectMapper.writeValueAsString(event));
        } catch (JsonProcessingException e) {
            log.warn("审批事件序列化失败，拒绝并进入死信队列 eventId={} eventType={} bizId={}",
                    event.getEventId(), event.getEventType(), event.getBizId());
            throw new AmqpRejectAndDontRequeueException("审批事件序列化失败", e);
        }
        LocalDateTime now = LocalDateTime.now();
        auditEvent.setConsumedAt(now);
        auditEvent.setCreateTime(now);

        try {
            sysAuditEventMapper.insert(auditEvent);
            log.info("审批事件已入库 eventId={} eventType={} bizId={}",
                    event.getEventId(), event.getEventType(), event.getBizId());
        } catch (DuplicateKeyException e) {
            // 并发重复投递时由唯一键兜底，视为已处理并 ack
            log.info("重复审批事件（唯一键冲突），忽略 eventId={} eventType={} bizId={}",
                    event.getEventId(), event.getEventType(), event.getBizId());
        } catch (DataAccessException e) {
            // 其它数据库异常交给 listener retry，重试耗尽后拒绝进入 DLQ
            log.warn("审批事件入库失败 eventId={} eventType={} bizId={} cause={}",
                    event.getEventId(), event.getEventType(), event.getBizId(), e.getClass().getSimpleName());
            throw e;
        }
    }

    private boolean isValid(ApprovalEvent event) {
        return event != null
                && StringUtils.hasText(event.getEventId())
                && event.getEventId().length() <= 64
                && StringUtils.hasText(event.getEventType())
                && ALLOWED_EVENT_TYPES.contains(event.getEventType())
                && event.getBizId() != null
                && event.getBizId() > 0
                && StringUtils.hasText(event.getStatus());
    }
}
