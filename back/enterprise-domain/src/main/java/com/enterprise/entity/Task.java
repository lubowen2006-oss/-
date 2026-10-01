package com.enterprise.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("task")
public class Task {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    private String description;

    private Long assigneeId;

    private String assigneeName;

    private String department;

    /**
     * 优先级: low-低, medium-中, high-高, urgent-紧急
     */
    private String priority;

    private LocalDate startDate;

    private LocalDate endDate;

    private Integer progress;

    /**
     * 状态: in_progress-进行中, completed-已完成, pending-待开始
     */
    private String status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;
}
