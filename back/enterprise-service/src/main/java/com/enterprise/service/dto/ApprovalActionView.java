package com.enterprise.service.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * WO-10A：时间线动作视图。
 */
@Data
public class ApprovalActionView {

    private Integer nodeNo;

    private String action;

    private Long operatorId;

    private String operatorName;

    private String comment;

    private LocalDateTime createTime;
}
