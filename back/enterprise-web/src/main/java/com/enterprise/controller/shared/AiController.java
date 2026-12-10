package com.enterprise.controller.shared;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.ai.dto.AiChatRequest;
import com.enterprise.ai.dto.AiGenerateRequest;
import com.enterprise.ai.service.AiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@Tag(name = "企业 AI", description = "基于企业业务数据的 AI 文案生成与对话")
@PreAuthorize("hasAuthority('ai:use')")
@RestController
@RequestMapping("/api/ai")
public class AiController {

    @Autowired
    private AiService aiService;

    /**
     * 按场景调用 AI 生成/润色文案
     */
    @Operation(summary = "AI 文案生成", description = "按 scene 场景生成或润色文案，scene 必填；调用失败时返回错误信息")
    @PostMapping("/generate")
    public Result<?> generate(@RequestBody AiGenerateRequest request) {
        if (request.getScene() == null || request.getScene().isBlank()) {
            log.warn("AI 文案生成被拒绝：缺少 scene userId={}", UserContext.getUserId());
            return Result.error("请指定 AI 场景 scene");
        }
        long start = System.currentTimeMillis();
        try {
            String text = aiService.generate(request);
            long cost = System.currentTimeMillis() - start;
            // 只记录场景、用户、耗时与结果长度，不记录 prompt/生成内容
            log.info("AI 文案生成成功 scene={} userId={} cost={}ms length={}",
                    request.getScene(), UserContext.getUserId(), cost, text == null ? 0 : text.length());
            return Result.success(text);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            log.error("AI 文案生成失败 scene={} userId={} cost={}ms errorType={}",
                    request.getScene(), UserContext.getUserId(), cost, e.getClass().getSimpleName());
            return Result.error(e.getMessage());
        }
    }

    /**
     * 企业 AI 对话（基于数据库业务快照）
     */
    @Operation(summary = "企业 AI 对话", description = "基于数据库业务快照回答企业相关问题，支持多轮消息")
    @PostMapping("/chat")
    public Result<?> chat(@RequestBody AiChatRequest request) {
        long start = System.currentTimeMillis();
        int historyCount = request.getHistory() == null ? 0 : request.getHistory().size();
        try {
            String reply = aiService.chatEnterprise(request);
            long cost = System.currentTimeMillis() - start;
            // 只记录用户、历史条数、耗时与结果长度，不记录对话内容
            log.info("企业 AI 对话成功 userId={} historyCount={} cost={}ms length={}",
                    UserContext.getUserId(), historyCount, cost, reply == null ? 0 : reply.length());
            return Result.success(reply);
        } catch (IllegalArgumentException e) {
            log.warn("企业 AI 对话参数错误 userId={} errorType={}",
                    UserContext.getUserId(), e.getClass().getSimpleName());
            return Result.error(e.getMessage());
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            log.error("企业 AI 对话失败 userId={} historyCount={} cost={}ms errorType={}",
                    UserContext.getUserId(), historyCount, cost, e.getClass().getSimpleName());
            return Result.error(e.getMessage());
        }
    }
}
