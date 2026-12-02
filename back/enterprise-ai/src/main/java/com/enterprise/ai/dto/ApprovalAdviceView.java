package com.enterprise.ai.dto;

import lombok.Data;

import java.util.List;

/**
 * WO-11：审批风险研判结果。
 *
 * <p>风险等级与风险点由后端确定性规则产生；AI 只负责 summary/suggestion。
 * 不返回 AI Key、provider 原始异常或完整 prompt。</p>
 */
@Data
public class ApprovalAdviceView {

    private Long taskId;

    private String bizType;

    private Long bizId;

    private String riskLevel;

    private List<String> riskPoints;

    private String summary;

    private String suggestion;

    private Boolean fallback;

    private String model;

    private Long costMs;
}
