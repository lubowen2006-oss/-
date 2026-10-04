package com.enterprise.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * WO-10A：待办/已办联表查询行对象。
 *
 * <p>放在 domain 模块，Service 负责转换为 web 层 DTO，避免 domain 反向依赖 service。</p>
 */
@Data
public class ApprovalTaskRow {

    private Long taskId;

    private Long instanceId;

    private Integer nodeNo;

    private String nodeName;

    private String taskStatus;

    private LocalDateTime dueAt;

    private LocalDateTime createTime;

    /** F5：任务实际处理时间（待办为 null）。 */
    private LocalDateTime actedAt;

    private String bizType;

    private Long bizId;

    private String instanceStatus;

    private Long applicantId;

    private String applicantName;

    private String leaveType;

    private LocalDateTime leaveStartDate;

    private LocalDateTime leaveEndDate;

    private Integer leaveDays;

    private String reimbType;

    private BigDecimal reimbAmount;
}
