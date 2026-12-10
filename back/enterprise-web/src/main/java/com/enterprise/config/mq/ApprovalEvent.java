package com.enterprise.config.mq;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * WO-07：审批完成事件。
 *
 * <p>仅包含审批审计所需的最小业务字段，不包含密码、token 等敏感信息。
 * 事件通过 Spring AMQP 的 JSON converter 序列化，消费者按 eventId 幂等入库。</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApprovalEvent {

    /** 事件唯一标识（UUID），消费端幂等键。 */
    private String eventId;

    /** 事件类型：leave.approved / leave.rejected / reimbursement.approved / reimbursement.rejected。 */
    private String eventType;

    /** 业务主键：leave_request.id 或 reimbursement.id。 */
    private Long bizId;

    /** 申请人用户 ID。 */
    private Long applicantId;

    /** 审批人用户 ID。 */
    private Long approverId;

    /** 审批结果：approved / rejected。 */
    private String status;

    /** 审批意见，可为 null。 */
    private String comment;

    /** 事件发生时间。 */
    private LocalDateTime occurredAt;
}
