package com.enterprise.service.dto;

import lombok.Data;

import java.util.List;

/**
 * WO-10A：审批实例时间线视图。
 */
@Data
public class ApprovalInstanceView {

    private Long instanceId;

    private String bizType;

    private Long bizId;

    private String status;

    private Integer currentNode;

    private Integer totalNodes;

    private Long applicantId;

    private String applicantName;

    private String bizStatus;

    private String title;

    private String summary;

    private List<ApprovalNodeView> nodes;

    private List<ApprovalActionView> actions;
}
