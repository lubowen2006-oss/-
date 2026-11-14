package com.enterprise.service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * WO-10A：审批统计。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApprovalStats {

    private Long pending;

    private Long overdue;

    private Long doneToday;
}
