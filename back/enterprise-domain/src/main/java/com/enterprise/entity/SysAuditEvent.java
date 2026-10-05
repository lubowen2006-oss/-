package com.enterprise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * WO-07：审批审计事件表 {@code sys_audit_event}。
 *
 * <p>eventId 为消费端幂等键（唯一索引 uk_event_id），不做逻辑删除。</p>
 */
@Data
@TableName("sys_audit_event")
public class SysAuditEvent {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String eventId;

    private String eventType;

    private Long bizId;

    private Long applicantId;

    private Long approverId;

    private String status;

    /** 完整事件 JSON，用于审计追溯。 */
    private String payload;

    private LocalDateTime consumedAt;

    private LocalDateTime createTime;
}
