package com.enterprise.service.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * WO-10A：待办/已办任务视图。
 */
@Data
public class ApprovalTaskView {

    private Long taskId;

    private Long instanceId;

    private String bizType;

    private Long bizId;

    private Integer nodeNo;

    private String nodeName;

    private String taskStatus;

    private String instanceStatus;

    private Long applicantId;

    private String applicantName;

    private String title;

    private String summary;

    private LocalDateTime dueAt;

    private Boolean overdue;

    private LocalDateTime createTime;

    /** F5：任务实际处理时间；待办为 null。 */
    private LocalDateTime actedAt;
}
