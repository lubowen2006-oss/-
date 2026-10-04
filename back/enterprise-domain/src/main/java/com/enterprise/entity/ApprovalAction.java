package com.enterprise.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * WO-10A：审批动作日志（SUBMIT / APPROVE / REJECT / SKIP / TRANSFER / CANCEL / OVERRIDE）。
 */
@Data
@TableName("approval_action")
public class ApprovalAction {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long instanceId;

    private Long taskId;

    private Integer nodeNo;

    private String action;

    private Long operatorId;

    private String operatorName;

    private Long fromAssigneeId;

    private Long toAssigneeId;

    private String comment;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
