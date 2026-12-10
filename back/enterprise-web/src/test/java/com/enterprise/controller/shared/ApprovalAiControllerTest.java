package com.enterprise.controller.shared;

import com.enterprise.ai.dto.ApprovalAdviceRequest;
import com.enterprise.ai.dto.ApprovalAdviceView;
import com.enterprise.ai.service.ApprovalAiService;
import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WO-11：审批风险研判 Controller 纯单元测试。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApprovalAiControllerTest {

    @Mock
    private ApprovalAiService approvalAiService;

    private ApprovalAiController approvalAiController;

    @BeforeEach
    void setUp() {
        approvalAiController = new ApprovalAiController(approvalAiService);
        UserContext.setUserId(2L);
        UserContext.setRole("employee");
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("正常返回：透传 taskId 与当前用户，返回研判结果")
    void shouldReturnAdvice() {
        ApprovalAdviceRequest request = new ApprovalAdviceRequest();
        request.setTaskId(60L);
        ApprovalAdviceView view = new ApprovalAdviceView();
        view.setTaskId(60L);
        view.setRiskLevel("MEDIUM");
        view.setRiskPoints(List.of("报销金额 2500 元（≥2000 元），需二级审批"));
        when(approvalAiService.advise(request, 2L)).thenReturn(view);

        Result<ApprovalAdviceView> result = approvalAiController.approvalAdvice(request);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isSameAs(view);
        verify(approvalAiService).advise(request, 2L);
    }

    @Test
    @DisplayName("taskId 为空：400")
    void shouldReject400_whenTaskIdMissing() {
        assertThatThrownBy(() -> approvalAiController.approvalAdvice(new ApprovalAdviceRequest()))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请指定审批任务 taskId");
    }

    @Test
    @DisplayName("请求体为空：400")
    void shouldReject400_whenBodyMissing() {
        assertThatThrownBy(() -> approvalAiController.approvalAdvice(null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请指定审批任务 taskId");
    }

    @Test
    @DisplayName("Service 403：透传越权异常")
    void shouldPropagate403() {
        ApprovalAdviceRequest request = new ApprovalAdviceRequest();
        request.setTaskId(60L);
        when(approvalAiService.advise(request, 2L))
                .thenThrow(new BusinessException(403, "无权查看该审批任务的风险研判"));

        assertThatThrownBy(() -> approvalAiController.approvalAdvice(request))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(403));
    }

    @Test
    @DisplayName("Service 400：透传已处理/未来节点异常")
    void shouldPropagate400() {
        ApprovalAdviceRequest request = new ApprovalAdviceRequest();
        request.setTaskId(60L);
        when(approvalAiService.advise(request, 2L))
                .thenThrow(new BusinessException("任务已被处理，请刷新后重试"));

        assertThatThrownBy(() -> approvalAiController.approvalAdvice(request))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(400));
    }
}
