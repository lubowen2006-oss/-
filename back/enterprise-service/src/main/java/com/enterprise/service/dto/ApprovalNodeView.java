package com.enterprise.service.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * WO-10A：时间线节点视图。
 */
@Data
public class ApprovalNodeView {

    private Integer nodeNo;

    private String nodeName;

    private Long assigneeId;

    private String assigneeName;

    private String status;

    private String comment;

    private LocalDateTime actedAt;

    private LocalDateTime dueAt;
}
