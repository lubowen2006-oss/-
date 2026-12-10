package com.enterprise.ai.service;

import com.enterprise.ai.dto.AiChatMessage;
import com.enterprise.ai.dto.AiChatRequest;
import com.enterprise.ai.dto.AiGenerateRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 基于 Spring AI 的企业办公助手
 */
@Slf4j
@Service
public class AiService {

    /** DeepSeek 推理模型在 token 上限较小时可能只输出 reasoning、content 为空；空内容最多重试 3 次。 */
    private static final int MAX_EMPTY_RETRIES = 3;

    private static final String BASE_SYSTEM =
            "你是企业后台管理系统的智能办公助手，帮助员工和管理员处理请假、报销、工作日志、公告等业务文案。" +
            "回答使用简体中文，语气专业、简洁，不要编造未提供的数据。";

    private static final String ENTERPRISE_AI_SYSTEM =
            "你是「企业AI」智能助手，嵌入在企业后台管理系统中。" +
            "你只能根据下方提供的【系统数据库快照】回答用户关于考勤、请假、工资、报销、工作日志、公告、部门等问题。" +
            "如果快照中没有相关信息，请如实说明「当前数据中未找到相关记录」，不要编造。" +
            "回答简洁清晰，使用简体中文，必要时用条目列举。" +
            "回答尽量控制在 300 字以内；表格或列表不要超过 6 行，明细过多时只给汇总和代表性示例，避免输出被截断。";

    private final ChatModel chatModel;
    private final AiContextService aiContextService;

    public AiService(ChatModel chatModel, AiContextService aiContextService) {
        this.chatModel = chatModel;
        this.aiContextService = aiContextService;
    }

    public String generate(AiGenerateRequest request) {
        String scene = request.getScene() == null ? "" : request.getScene().trim();
        String content = request.getContent() == null ? "" : request.getContent().trim();
        Map<String, Object> context = request.getContext() == null ? Map.of() : request.getContext();

        return switch (scene) {
            case "work-log" -> polishWorkLog(content, context);
            case "leave-reason" -> polishLeaveReason(content, context);
            case "reimbursement-reason" -> polishReimbursementReason(content, context);
            case "announcement-draft" -> draftAnnouncement(content, context);
            case "approval-comment" -> suggestApprovalComment(content, context);
            default -> chat(BASE_SYSTEM, "请根据以下内容给出简短建议：\n" + content);
        };
    }

    /**
     * 企业 AI 对话：自动注入当前用户可见的数据库业务快照
     */
    public String chatEnterprise(AiChatRequest request) {
        if (request.getMessage() == null || request.getMessage().isBlank()) {
            throw new IllegalArgumentException("请输入问题");
        }
        String snapshot = aiContextService.buildContextSnapshot();
        String systemPrompt = ENTERPRISE_AI_SYSTEM + "\n\n===== 系统数据库快照 =====\n" + snapshot;

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(systemPrompt));

        if (request.getHistory() != null) {
            List<AiChatMessage> history = request.getHistory();
            int start = Math.max(0, history.size() - 10);
            for (AiChatMessage item : history.subList(start, history.size())) {
                if (item.getContent() == null || item.getContent().isBlank()) {
                    continue;
                }
                if ("assistant".equalsIgnoreCase(item.getRole())) {
                    messages.add(new AssistantMessage(item.getContent()));
                } else {
                    messages.add(new UserMessage(item.getContent()));
                }
            }
        }

        messages.add(new UserMessage(request.getMessage().trim()));
        return callChatModel(messages);
    }

    public String chat(String systemPrompt, String userMessage) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(systemPrompt));
        messages.add(new UserMessage(userMessage));
        return callChatModel(messages);
    }

    private String callChatModel(List<Message> messages) {
        RuntimeException lastError = null;
        for (int attempt = 1; attempt <= MAX_EMPTY_RETRIES; attempt++) {
            try {
                String text = chatModel.call(new Prompt(messages)).getResult().getOutput().getText();
                if (text != null && !text.isBlank()) {
                    return text;
                }
                log.warn("AI 返回空内容，准备重试 attempt={}/{}", attempt, MAX_EMPTY_RETRIES);
            } catch (Exception e) {
                lastError = new RuntimeException("AI 服务调用失败: " + e.getMessage(), e);
                log.warn("AI 调用异常，准备重试 attempt={}/{} errorType={}",
                        attempt, MAX_EMPTY_RETRIES, e.getClass().getSimpleName());
            }
        }
        if (lastError != null) {
            throw lastError;
        }
        throw new RuntimeException("AI 服务返回空内容，请稍后重试");
    }

    private String polishWorkLog(String content, Map<String, Object> context) {
        String date = stringVal(context.get("date"));
        String system = BASE_SYSTEM + "请将员工的工作记录润色为正式、条理清晰的工作日志，100-200字，使用第一人称。";
        String user = "日期：" + (date.isEmpty() ? "今日" : date) + "\n原始内容：\n" +
                (content.isEmpty() ? "请根据常见办公场景生成一条示例工作日志" : content);
        return chat(system, user);
    }

    private String polishLeaveReason(String content, Map<String, Object> context) {
        String type = stringVal(context.get("type"));
        String days = stringVal(context.get("days"));
        String system = BASE_SYSTEM + "请将请假原因润色为简洁、得体的书面说明，80字以内，不要添加虚假细节。";
        String user = "请假类型：" + type + "\n请假天数：" + days + "\n原始原因：\n" + content;
        return chat(system, user);
    }

    private String polishReimbursementReason(String content, Map<String, Object> context) {
        String type = stringVal(context.get("type"));
        String amount = stringVal(context.get("amount"));
        String system = BASE_SYSTEM + "请将报销说明润色为正式、清晰的报销事由描述，80字以内。";
        String user = "报销类型：" + type + "\n金额：" + amount + " 元\n原始说明：\n" + content;
        return chat(system, user);
    }

    private String draftAnnouncement(String content, Map<String, Object> context) {
        String title = stringVal(context.get("title"));
        String type = stringVal(context.get("type"));
        String system = BASE_SYSTEM + "请撰写企业公告正文，150-300字，结构清晰，包含背景、安排与注意事项。";
        String user = "公告标题：" + title + "\n公告类型：" + type + "\n补充要求：\n" +
                (content.isEmpty() ? "无" : content);
        return chat(system, user);
    }

    private String suggestApprovalComment(String content, Map<String, Object> context) {
        boolean approved = Boolean.TRUE.equals(context.get("approved"))
                || "true".equalsIgnoreCase(stringVal(context.get("approved")));
        String employeeName = stringVal(context.get("employeeName"));
        String leaveType = stringVal(context.get("type"));
        String days = stringVal(context.get("days"));
        String reason = stringVal(context.get("reason"));
        String system = BASE_SYSTEM + "请生成一条简短的审批意见，30字以内，适合填入审批系统。";
        String action = approved ? "批准" : "拒绝";
        String user = "操作：" + action + "\n员工：" + employeeName + "\n请假类型：" + leaveType +
                "\n天数：" + days + "\n请假原因：" + reason +
                "\n已有备注：" + (content.isEmpty() ? "无" : content);
        return chat(system, user);
    }

    private String stringVal(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
