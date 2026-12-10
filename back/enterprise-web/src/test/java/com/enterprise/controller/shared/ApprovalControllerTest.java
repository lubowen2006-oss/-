package com.enterprise.controller.shared;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.common.exception.BusinessException;
import com.enterprise.service.ApprovalWorkflowService;
import com.enterprise.service.dto.ApprovalActResult;
import com.enterprise.service.dto.ApprovalInstanceView;
import com.enterprise.service.dto.ApprovalStats;
import com.enterprise.service.dto.ApprovalTaskView;
import com.enterprise.service.dto.ApprovalUserOption;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WO-10A：审批中心 Controller 纯单元测试。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApprovalControllerTest {

    @Mock
    private ApprovalWorkflowService approvalWorkflowService;

    private ApprovalController approvalController;

    @BeforeEach
    void setUp() {
        approvalController = new ApprovalController(approvalWorkflowService);
        UserContext.setUserId(2L);
        UserContext.setRole("employee");
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("待办：透传 scope/分页并返回分页结构")
    void shouldReturnMyTasks() {
        Page<ApprovalTaskView> page = new Page<>(1, 10);
        page.setRecords(List.of(new ApprovalTaskView()));
        page.setTotal(1);
        when(approvalWorkflowService.pageMyTasks(2L, "pending", 1, 10)).thenReturn(page);

        Result<?> result = approvalController.myTasks("pending", 1, 10);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isSameAs(page);
        verify(approvalWorkflowService).pageMyTasks(2L, "pending", 1, 10);
    }

    @Test
    @DisplayName("单条审批成功：返回审批结果")
    void shouldActSuccessfully() {
        ApprovalActResult actResult = new ApprovalActResult();
        actResult.setTaskId(10L);
        actResult.setFinalized(true);
        when(approvalWorkflowService.act(10L, 2L, true, "同意")).thenReturn(actResult);
        ApprovalController.ActRequest request = new ApprovalController.ActRequest();
        request.setApproved(true);
        request.setComment("同意");

        Result<?> result = approvalController.act(10L, request);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isSameAs(actResult);
        assertThat(result.getMessage()).isEqualTo("审批完成");
    }

    @Test
    @DisplayName("单条审批缺少 approved：400")
    void shouldRejectAct_whenApprovedMissing() {
        ApprovalController.ActRequest request = new ApprovalController.ActRequest();
        request.setComment("同意");

        assertThatThrownBy(() -> approvalController.act(10L, request))
                .isInstanceOf(BusinessException.class)
                .hasMessage("审批结果不能为空");
    }

    @Test
    @DisplayName("批量审批超过 50 条：400")
    void shouldRejectBatch_whenMoreThanFifty() {
        ApprovalController.BatchActRequest request = new ApprovalController.BatchActRequest();
        List<Long> taskIds = new ArrayList<>();
        for (long i = 1; i <= 51; i++) {
            taskIds.add(i);
        }
        request.setTaskIds(taskIds);
        request.setApproved(true);

        assertThatThrownBy(() -> approvalController.batchAct(request))
                .isInstanceOf(BusinessException.class)
                .hasMessage("单次批量审批不能超过50条");
    }

    @Test
    @DisplayName("批量审批部分成功：成功/失败计数正确")
    void shouldReturnPartialResult_whenBatchAct() {
        ApprovalController.BatchActRequest request = new ApprovalController.BatchActRequest();
        request.setTaskIds(List.of(11L, 12L));
        request.setApproved(true);
        request.setComment("同意");
        when(approvalWorkflowService.act(11L, 2L, true, "同意")).thenReturn(new ApprovalActResult());
        when(approvalWorkflowService.act(12L, 2L, true, "同意"))
                .thenThrow(new BusinessException("任务已被处理"));

        Result<?> result = approvalController.batchAct(request);

        assertThat(result.getMessage()).isEqualTo("批量审批完成");
        assertThat(result.getData()).isInstanceOf(com.enterprise.service.dto.ApprovalBatchResult.class);
        com.enterprise.service.dto.ApprovalBatchResult batch =
                (com.enterprise.service.dto.ApprovalBatchResult) result.getData();
        assertThat(batch.getSuccessCount()).isEqualTo(1);
        assertThat(batch.getFailCount()).isEqualTo(1);
        assertThat(batch.getResults()).hasSize(2);
        assertThat(batch.getResults().get(1).getMessage()).isEqualTo("任务已被处理");
    }

    @Test
    @DisplayName("统计：返回 pending/overdue/doneToday")
    void shouldReturnStats() {
        when(approvalWorkflowService.stats(2L)).thenReturn(new ApprovalStats(3L, 1L, 2L));

        Result<?> result = approvalController.stats();

        assertThat(result.getData()).isEqualTo(new ApprovalStats(3L, 1L, 2L));
    }

    @Test
    @DisplayName("可转交人：透传 taskId")
    void shouldReturnAssignees() {
        when(approvalWorkflowService.assignees(10L, 2L))
                .thenReturn(List.of(new ApprovalUserOption(7L, "孙丽", "市场主管")));

        Result<?> result = approvalController.assignees(10L);

        assertThat(result.getData()).asList().hasSize(1);
        verify(approvalWorkflowService).assignees(10L, 2L);
    }

    @Test
    @DisplayName("时间线：查询当前用户可见性并带上 override 标记")
    void shouldReturnInstanceView() {
        ApprovalInstanceView view = new ApprovalInstanceView();
        view.setInstanceId(900L);
        when(approvalWorkflowService.canOverride(2L)).thenReturn(false);
        when(approvalWorkflowService.getInstanceView("LEAVE", 100L, 2L, false)).thenReturn(view);

        Result<?> result = approvalController.instance("LEAVE", 100L);

        assertThat(result.getData()).isSameAs(view);
        verify(approvalWorkflowService).getInstanceView("LEAVE", 100L, 2L, false);
    }

    @Test
    @DisplayName("转交缺少 toUserId：400")
    void shouldRejectTransfer_whenTargetMissing() {
        ApprovalController.TransferRequest request = new ApprovalController.TransferRequest();

        assertThatThrownBy(() -> approvalController.transfer(10L, request))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请选择转交人");
    }
}
