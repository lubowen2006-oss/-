package com.enterprise.ai.dto;

import lombok.Data;

import java.util.HashMap;
import java.util.Map;

@Data
public class AiGenerateRequest {

    /** 场景：work-log / leave-reason / reimbursement-reason / announcement-draft / approval-comment */
    private String scene;

    /** 用户输入的原始内容或关键词 */
    private String content;

    /** 附加上下文，如请假类型、金额等 */
    private Map<String, Object> context = new HashMap<>();
}
