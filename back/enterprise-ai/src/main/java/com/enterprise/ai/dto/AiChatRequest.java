package com.enterprise.ai.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class AiChatRequest {

    /** 用户当前提问 */
    private String message;

    /** 多轮对话历史（可选，最近若干条） */
    private List<AiChatMessage> history = new ArrayList<>();
}
