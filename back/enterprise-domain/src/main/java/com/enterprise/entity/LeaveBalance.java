package com.enterprise.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * WO-10A：假期额度台账（用户 + 年度 + 假期类型唯一）。
 */
@Data
@TableName("leave_balance")
public class LeaveBalance {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 年度，例如 2026。 */
    @TableField("`year`")
    private Integer year;

    /** 假期类型：年假 / 病假 / 事假。 */
    private String leaveType;

    private Integer totalDays;

    private Integer usedDays;

    private Integer version;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
