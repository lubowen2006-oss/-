package com.enterprise.listener;

import com.enterprise.config.mq.ApprovalEventPublisher;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.entity.Reimbursement;
import com.enterprise.service.LeaveRequestService;
import com.enterprise.service.ReimbursementService;
import com.enterprise.service.event.ApprovalFinalizedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * WO-10A：审批终态事件监听器。
 *
 * <p>只有最终通过/驳回才发布 Spring 事件；此处等事务提交后再转 RabbitMQ，
 * 事务回滚不会发 MQ。MQ 故障由 {@link ApprovalEventPublisher} 吞掉并只记 WARN。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApprovalFinalizedListener {

    private final LeaveRequestService leaveRequestService;

    private final ReimbursementService reimbursementService;

    private final ApprovalEventPublisher approvalEventPublisher;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onApprovalFinalized(ApprovalFinalizedEvent event) {
        if (event == null || event.getBizType() == null || event.getBizId() == null) {
            return;
        }
        try {
            if ("LEAVE".equals(event.getBizType())) {
                LeaveRequest leaveRequest = leaveRequestService.getById(event.getBizId());
                if (leaveRequest == null) {
                    log.warn("[approval-mq] 请假记录不存在，跳过事件 bizId={}", event.getBizId());
                    return;
                }
                approvalEventPublisher.publishLeave(leaveRequest, event.getApproverId());
                return;
            }
            if ("REIMBURSEMENT".equals(event.getBizType())) {
                Reimbursement reimbursement = reimbursementService.getById(event.getBizId());
                if (reimbursement == null) {
                    log.warn("[approval-mq] 报销记录不存在，跳过事件 bizId={}", event.getBizId());
                    return;
                }
                approvalEventPublisher.publishReimbursement(reimbursement, event.getApproverId());
                return;
            }
            log.warn("[approval-mq] 未知业务类型，跳过事件 bizType={} bizId={}",
                    event.getBizType(), event.getBizId());
        } catch (RuntimeException e) {
            // 事件发布失败不影响审批结果，只记异常类型
            log.warn("[approval-mq] 审批事件处理失败 bizType={} bizId={} cause={}",
                    event.getBizType(), event.getBizId(), e.getClass().getSimpleName());
        }
    }
}
