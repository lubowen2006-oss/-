package com.enterprise.service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * WO-10A：可转交人员选项。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApprovalUserOption {

    private Long id;

    private String realName;

    private String position;
}
