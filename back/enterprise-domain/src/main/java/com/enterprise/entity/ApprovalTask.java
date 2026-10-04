package com.enterprise.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * WO-10A：审批任务，一个节点一条。
 *
 * <p>状态：PENDING / APPROVED / REJECTED / SKIPPED。</p>
 */
@Data
@TableName("approval_task")
public class ApprovalTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long instanceId;

    private Integer nodeNo;

    private String nodeName;

    private Long assigneeId;

    private String assigneeName;

    private String status;

    /** 审批意见，转义列名避免 MySQL 关键字歧义。 */
    @TableField("`comment`")
    private String comment;

    private LocalDateTime actedAt;

    private LocalDateTime dueAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
