package com.enterprise.ai.dto;

import lombok.Data;

/**
 * WO-11：审批风险研判请求。
 *
 * <p>前端只允许传 taskId；业务类型、业务主键、金额、天数、额度等事实全部由后端读取。</p>
 */
@Data
public class ApprovalAdviceRequest {

    private Long taskId;
}
