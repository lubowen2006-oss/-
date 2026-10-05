package com.enterprise.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * WO-10A：审批实例，一个业务单据（请假/报销）一条。
 *
 * <p>状态：RUNNING / APPROVED / REJECTED / CANCELLED。</p>
 */
@Data
@TableName("approval_instance")
public class ApprovalInstance {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** LEAVE / REIMBURSEMENT。 */
    private String bizType;

    private Long bizId;

    private Long applicantId;

    private String status;

    private Integer currentNode;

    private Integer totalNodes;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
