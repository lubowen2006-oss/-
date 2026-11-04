package com.enterprise.service.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * WO-10A：审批终态事件（仅最终通过/驳回发布，由 AFTER_COMMIT 监听器转 MQ）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApprovalFinalizedEvent {

    private String bizType;

    private Long bizId;

    private Long applicantId;

    private Long approverId;

    private String status;

    private String comment;
}
