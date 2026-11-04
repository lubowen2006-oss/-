package com.enterprise.service.dto;

import lombok.Data;

/**
 * WO-10A：单条审批结果。
 */
@Data
public class ApprovalActResult {

    private Long taskId;

    private Long instanceId;

    private String bizType;

    private Long bizId;

    private String instanceStatus;

    private String bizStatus;

    private Boolean finalized;

    private String nextAssigneeName;
}
