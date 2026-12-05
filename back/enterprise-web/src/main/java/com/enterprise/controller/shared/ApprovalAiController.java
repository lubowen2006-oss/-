package com.enterprise.controller.shared;

import com.enterprise.ai.dto.ApprovalAdviceRequest;
import com.enterprise.ai.dto.ApprovalAdviceView;
import com.enterprise.ai.service.ApprovalAiService;
import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.common.exception.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * WO-11：审批风险研判接口。
 *
 * <p>不能挂在 {@code AiController} 上：那里类级 {@code ai:use} 会挡住只有
 * {@code approval:act} 的审批人。这里独立声明方法级权限。</p>
 */
@Slf4j
@Tag(name = "企业 AI", description = "基于企业业务数据的 AI 文案生成、对话与审批风险研判")
@RestController
@RequestMapping("/api/ai")
public class ApprovalAiController {

    private final ApprovalAiService approvalAiService;

    public ApprovalAiController(ApprovalAiService approvalAiService) {
        this.approvalAiService = approvalAiService;
    }

    @Operation(summary = "审批风险研判",
            description = "前端只传 taskId；后端读取真实审批事实并输出风险等级、风险点、摘要与建议，AI 失败时降级返回 200")
    @PreAuthorize("hasAuthority('approval:act')")
    @PostMapping("/approval-advice")
    public Result<ApprovalAdviceView> approvalAdvice(
            @RequestBody(required = false) ApprovalAdviceRequest request) {
        if (request == null || request.getTaskId() == null) {
            throw new BusinessException("请指定审批任务 taskId");
        }
        Long userId = UserContext.getUserId();
        ApprovalAdviceView view = approvalAiService.advise(request, userId);
        return Result.success(view);
    }
}
