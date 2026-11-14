package com.enterprise.service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * WO-10A：审批链节点（内部 DTO，由 {@code ApprovalChainFactory} 生成）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApprovalNode {

    private Integer nodeNo;

    private String nodeName;

    private Long assigneeId;

    private String assigneeName;
}
