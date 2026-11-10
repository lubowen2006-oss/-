package com.enterprise.service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * WO-10A：假期余额视图。
 *
 * <p>会被写入 Redis（cacheName=leaveBalance），必须是可 JSON 序列化的普通类，
 * 不要改成 record / 匿名类 / 泛型通配符结构。</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LeaveBalanceView implements Serializable {

    private String leaveType;

    private Integer year;

    private Integer totalDays;

    private Integer usedDays;

    private Integer remainingDays;
}
