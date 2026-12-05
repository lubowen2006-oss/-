package com.enterprise.ai.service;

import com.enterprise.ai.dto.ApprovalAdviceRequest;
import com.enterprise.ai.dto.ApprovalAdviceView;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.enterprise.common.exception.BusinessException;
import com.enterprise.entity.ApprovalInstance;
import com.enterprise.entity.ApprovalTask;
import com.enterprise.entity.Department;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.entity.Reimbursement;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.ApprovalInstanceMapper;
import com.enterprise.mapper.ApprovalTaskMapper;
import com.enterprise.service.ApprovalWorkflowService;
import com.enterprise.service.DepartmentService;
import com.enterprise.service.LeaveBalanceService;
import com.enterprise.service.LeaveRequestService;
import com.enterprise.service.ReimbursementService;
import com.enterprise.service.SysUserService;
import com.enterprise.service.dto.LeaveBalanceView;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WO-11：审批风险研判服务纯单元测试。
 *
 * <p>纯 Mockito，不启动 Spring、不连真实 AI；ObjectMapper 使用真实实例
 * （仅注册 JavaTimeModule 以序列化 LocalDateTime）。</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApprovalAiServiceTest {

    private static final Long APPLICANT_ID = 3L;
    private static final Long APPROVER_ID = 2L;
    private static final Long ADMIN_ID = 1L;
    private static final Long TASK_ID = 10L;
    private static final Long INSTANCE_ID = 900L;
    private static final Long LEAVE_ID = 100L;
    private static final Long REIMBURSEMENT_ID = 200L;

    @Mock
    private ApprovalTaskMapper approvalTaskMapper;

    @Mock
    private ApprovalInstanceMapper approvalInstanceMapper;

    @Mock
    private LeaveRequestService leaveRequestService;

    @Mock
    private ReimbursementService reimbursementService;

    @Mock
    private LeaveBalanceService leaveBalanceService;

    @Mock
    private SysUserService sysUserService;

    @Mock
    private DepartmentService departmentService;

    @Mock
    private ApprovalWorkflowService approvalWorkflowService;

    @Mock
    private AiService aiService;

    private ApprovalAiService approvalAiService;

    private ApprovalTask pendingTask;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        approvalAiService = new ApprovalAiService(approvalTaskMapper, approvalInstanceMapper,
                leaveRequestService, reimbursementService, leaveBalanceService, sysUserService,
                departmentService, approvalWorkflowService, aiService, objectMapper, "deepseek-chat");

        pendingTask = task(TASK_ID, 1, APPROVER_ID, "PENDING");
        when(approvalTaskMapper.selectById(TASK_ID)).thenReturn(pendingTask);
        when(approvalWorkflowService.canOverride(APPROVER_ID)).thenReturn(false);
        when(approvalWorkflowService.canOverride(APPLICANT_ID)).thenReturn(false);
        when(approvalTaskMapper.selectByInstance(INSTANCE_ID)).thenReturn(List.of(pendingTask));
        when(approvalInstanceMapper.selectByApplicant(APPLICANT_ID)).thenReturn(List.of());

        SysUser applicant = new SysUser();
        applicant.setId(APPLICANT_ID);
        applicant.setRealName("张伟");
        applicant.setDepartmentId(1L);
        applicant.setPosition("前端工程师");
        applicant.setStatus(1);
        when(sysUserService.getById(APPLICANT_ID)).thenReturn(applicant);
        Department department = new Department();
        department.setId(1L);
        department.setName("技术部");
        when(departmentService.getById(1L)).thenReturn(department);

        when(aiService.chat(anyString(), anyString()))
                .thenReturn("{\"summary\":\"AI摘要：风险可控\",\"suggestion\":\"同意，请做好工作交接\"}");
    }

    // ------------------------------------------------------------------
    // 构造工具
    // ------------------------------------------------------------------

    private ApprovalTask task(Long id, int nodeNo, Long assigneeId, String status) {
        ApprovalTask task = new ApprovalTask();
        task.setId(id);
        task.setInstanceId(INSTANCE_ID);
        task.setNodeNo(nodeNo);
        task.setNodeName(nodeNo == 1 ? "部门主管审批" : "人事审批");
        task.setAssigneeId(assigneeId);
        task.setAssigneeName("李明");
        task.setStatus(status);
        task.setCreateTime(LocalDateTime.now().minusHours(2));
        task.setDueAt(LocalDateTime.now().plusHours(24));
        return task;
    }

    private ApprovalInstance instance(String bizType, Long bizId, int currentNode, int totalNodes) {
        ApprovalInstance instance = new ApprovalInstance();
        instance.setId(INSTANCE_ID);
        instance.setBizType(bizType);
        instance.setBizId(bizId);
        instance.setApplicantId(APPLICANT_ID);
        instance.setStatus("RUNNING");
        instance.setCurrentNode(currentNode);
        instance.setTotalNodes(totalNodes);
        instance.setCreateTime(LocalDateTime.now().minusHours(3));
        instance.setUpdateTime(LocalDateTime.now().minusHours(2));
        return instance;
    }

    private LeaveRequest leave(String type, int days, LocalDateTime start, LocalDateTime end) {
        LeaveRequest leave = new LeaveRequest();
        leave.setId(LEAVE_ID);
        leave.setUserId(APPLICANT_ID);
        leave.setEmployeeName("张伟");
        leave.setLeaveType(type);
        leave.setStartDate(start);
        leave.setEndDate(end);
        leave.setDays(days);
        leave.setReason("家中有事");
        leave.setStatus("pending");
        leave.setApprovalNode(1);
        leave.setApprovalTotal(1);
        return leave;
    }

    private Reimbursement reimbursement(BigDecimal amount, String attachments) {
        Reimbursement reimbursement = new Reimbursement();
        reimbursement.setId(REIMBURSEMENT_ID);
        reimbursement.setUserId(APPLICANT_ID);
        reimbursement.setEmployeeName("张伟");
        reimbursement.setType("办公用品");
        reimbursement.setAmount(amount);
        reimbursement.setReason("采购办公用品");
        reimbursement.setAttachments(attachments);
        reimbursement.setStatus("pending");
        reimbursement.setApprovalNode(1);
        reimbursement.setApprovalTotal(2);
        reimbursement.setCreateTime(LocalDateTime.now().minusHours(4));
        return reimbursement;
    }

    private void stubLeave(LeaveRequest leave, int totalDays, int usedDays, int remainingDays) {
        ApprovalInstance instance = instance("LEAVE", LEAVE_ID, 1, 1);
        when(approvalInstanceMapper.selectById(INSTANCE_ID)).thenReturn(instance);
        when(leaveRequestService.getById(LEAVE_ID)).thenReturn(leave);
        when(leaveBalanceService.getBalances(eq(APPLICANT_ID), anyInt()))
                .thenReturn(List.of(new LeaveBalanceView(leave.getLeaveType(), 2026,
                        totalDays, usedDays, remainingDays)));
    }

    private void stubReimbursement(Reimbursement reimbursement) {
        ApprovalInstance instance = instance("REIMBURSEMENT", REIMBURSEMENT_ID, 1, 2);
        when(approvalInstanceMapper.selectById(INSTANCE_ID)).thenReturn(instance);
        when(reimbursementService.getById(REIMBURSEMENT_ID)).thenReturn(reimbursement);
        when(reimbursementService.list(any(Wrapper.class))).thenReturn(List.of());
    }

    private ApprovalAdviceView adviseAsApprover() {
        ApprovalAdviceRequest request = new ApprovalAdviceRequest();
        request.setTaskId(TASK_ID);
        return approvalAiService.advise(request, APPROVER_ID);
    }

    // ------------------------------------------------------------------
    // 请假规则
    // ------------------------------------------------------------------

    @Test
    @DisplayName("请假 LOW：2 天、余额充足、无历史 → LOW，AI 返回合法 JSON 不降级")
    void shouldReturnLow_whenLeaveIsTwoDaysAndBalanceEnough() {
        LeaveRequest leave = leave("事假", 2,
                LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 23, 18, 0));
        stubLeave(leave, 5, 0, 5);

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("LOW");
        assertThat(view.getRiskPoints()).isEmpty();
        assertThat(view.getFallback()).isFalse();
        assertThat(view.getSummary()).isEqualTo("AI摘要：风险可控");
        assertThat(view.getSuggestion()).isEqualTo("同意，请做好工作交接");
        assertThat(view.getModel()).isEqualTo("deepseek-chat");
        assertThat(view.getCostMs()).isNotNegative();
        assertThat(view.getBizType()).isEqualTo("LEAVE");
        assertThat(view.getBizId()).isEqualTo(LEAVE_ID);
    }

    @Test
    @DisplayName("请假 MEDIUM：4–7 天需二级审批")
    void shouldReturnMedium_whenLeaveIsFourDays() {
        LeaveRequest leave = leave("年假", 4,
                LocalDateTime.of(2026, 12, 21, 9, 0),
                LocalDateTime.of(2026, 12, 24, 18, 0));
        stubLeave(leave, 5, 0, 5);

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("MEDIUM");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("需二级审批"));
        assertThat(view.getFallback()).isFalse();
    }

    @Test
    @DisplayName("请假 MEDIUM：通过后仅剩 1 天额度")
    void shouldReturnMedium_whenLeaveBalanceOnlyOneDayLeft() {
        LeaveRequest leave = leave("年假", 2,
                LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 23, 18, 0));
        stubLeave(leave, 5, 2, 3);

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("MEDIUM");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("仅剩 1 天"));
    }

    @Test
    @DisplayName("请假 HIGH：8 天及以上需三级审批")
    void shouldReturnHigh_whenLeaveIsEightDays() {
        LeaveRequest leave = leave("年假", 8,
                LocalDateTime.of(2026, 12, 21, 9, 0),
                LocalDateTime.of(2026, 12, 30, 18, 0));
        stubLeave(leave, 10, 0, 10);

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("HIGH");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("需三级审批"));
    }

    @Test
    @DisplayName("请假 HIGH：通过后额度用尽")
    void shouldReturnHigh_whenLeaveBalanceExhausted() {
        LeaveRequest leave = leave("事假", 2,
                LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 23, 18, 0));
        stubLeave(leave, 5, 3, 2);

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("HIGH");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("额度用尽"));
    }

    @Test
    @DisplayName("请假 MEDIUM：病假超过 3 天")
    void shouldReturnMedium_whenSickLeaveExceedsThreeDays() {
        LeaveRequest leave = leave("病假", 4,
                LocalDateTime.of(2026, 12, 21, 9, 0),
                LocalDateTime.of(2026, 12, 24, 18, 0));
        stubLeave(leave, 10, 0, 10);

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("MEDIUM");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("病假"));
    }

    // ------------------------------------------------------------------
    // 报销规则
    // ------------------------------------------------------------------

    @Test
    @DisplayName("报销 MEDIUM：2500 元、附件 1 → 二级审批但不触发无凭证")
    void shouldReturnMedium_whenReimbursementHasAttachment() {
        stubReimbursement(reimbursement(new BigDecimal("2500"), "[\"a.png\"]"));

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("MEDIUM");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("需二级审批"));
        assertThat(view.getRiskPoints()).noneMatch(point -> point.contains("未上传凭证"));
        assertThat(view.getFallback()).isFalse();
    }

    @Test
    @DisplayName("报销 HIGH：2500 元、附件 0 → 二级审批 + 大额无凭证（规则表）")
    void shouldReturnHigh_whenReimbursement2500WithoutAttachment() {
        stubReimbursement(reimbursement(new BigDecimal("2500"), null));

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("HIGH");
        assertThat(view.getRiskPoints())
                .anyMatch(point -> point.contains("需二级审批"))
                .anyMatch(point -> point.contains("大额报销未上传凭证"));
        assertThat(view.getFallback()).isFalse();
    }

    @Test
    @DisplayName("报销 HIGH：12000 元需三级审批（有凭证）")
    void shouldReturnHigh_whenReimbursementAmountAtLeastTenThousand() {
        stubReimbursement(reimbursement(new BigDecimal("12000"), "[\"a.png\"]"));

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("HIGH");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("需三级审批"));
        assertThat(view.getRiskPoints()).noneMatch(point -> point.contains("未上传凭证"));
    }

    @Test
    @DisplayName("报销 HIGH：1500 元大额无凭证")
    void shouldReturnHigh_whenLargeAmountWithoutAttachment() {
        stubReimbursement(reimbursement(new BigDecimal("1500"), ""));

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("HIGH");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("大额报销未上传凭证"));
    }

    @Test
    @DisplayName("报销 MEDIUM：近 90 天同类型同金额 → 疑似重复报销")
    void shouldReturnMedium_whenDuplicateReimbursement() {
        Reimbursement current = reimbursement(new BigDecimal("2500"), null);
        stubReimbursement(current);
        Reimbursement previous = reimbursement(new BigDecimal("2500"), null);
        previous.setId(201L);
        when(reimbursementService.list(any(Wrapper.class))).thenReturn(List.of(previous));

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("疑似重复报销"));
    }

    @Test
    @DisplayName("请假 MEDIUM：近 90 天被驳回 2 次")
    void shouldReturnMedium_whenRejectedTwiceInRecentNinetyDays() {
        LeaveRequest leave = leave("事假", 2,
                LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 23, 18, 0));
        stubLeave(leave, 5, 0, 5);

        ApprovalInstance oldInstance = instance("LEAVE", 77L, 2, 2);
        oldInstance.setId(800L);
        oldInstance.setUpdateTime(LocalDateTime.now().minusDays(10));
        ApprovalTask rejected = task(80L, 1, APPROVER_ID, "REJECTED");
        rejected.setActedAt(LocalDateTime.now().minusDays(11));
        ApprovalTask rejectedAgain = task(81L, 1, APPROVER_ID, "REJECTED");
        rejectedAgain.setActedAt(LocalDateTime.now().minusDays(12));
        when(approvalInstanceMapper.selectByApplicant(APPLICANT_ID))
                .thenReturn(List.of(oldInstance));
        when(approvalTaskMapper.selectByInstance(800L))
                .thenReturn(List.of(rejected, rejectedAgain));

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("MEDIUM");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("驳回 2 次"));
    }

    @Test
    @DisplayName("报销 MEDIUM：近 90 天被驳回 2 次")
    void shouldReturnMedium_whenReimbursementApplicantRejectedTwice() {
        stubReimbursement(reimbursement(new BigDecimal("800"), "[\"a.png\"]"));

        LocalDateTime recent = LocalDateTime.now().minusDays(5);
        ApprovalInstance first = instance("REIMBURSEMENT", 71L, 2, 2);
        first.setId(801L);
        first.setUpdateTime(recent);
        ApprovalTask firstRejected = task(81L, 1, APPROVER_ID, "REJECTED");
        firstRejected.setActedAt(recent);
        ApprovalInstance second = instance("REIMBURSEMENT", 72L, 2, 2);
        second.setId(802L);
        second.setUpdateTime(recent);
        ApprovalTask secondRejected = task(82L, 1, APPROVER_ID, "REJECTED");
        secondRejected.setActedAt(recent);
        when(approvalInstanceMapper.selectByApplicant(APPLICANT_ID))
                .thenReturn(List.of(first, second));
        when(approvalTaskMapper.selectByInstance(801L)).thenReturn(List.of(firstRejected));
        when(approvalTaskMapper.selectByInstance(802L)).thenReturn(List.of(secondRejected));

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("MEDIUM");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("驳回 2 次"));
    }

    // ------------------------------------------------------------------
    // AI 异常 / 非法输出 → 降级
    // ------------------------------------------------------------------

    @Test
    @DisplayName("AI 抛异常：200 降级，fallback=true 且建议非空")
    void shouldFallback_whenAiThrows() {
        stubReimbursement(reimbursement(new BigDecimal("2500"), "[\"a.png\"]"));
        when(aiService.chat(anyString(), anyString())).thenThrow(new RuntimeException("provider down"));

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getFallback()).isTrue();
        assertThat(view.getSuggestion()).isNotBlank();
        assertThat(view.getSummary()).isNotBlank();
        assertThat(view.getRiskLevel()).isEqualTo("MEDIUM");
        assertThat(view.getCostMs()).isNotNegative();
    }

    @Test
    @DisplayName("AI 返回非法 JSON：fallback=true，使用确定性建议")
    void shouldFallback_whenAiReturnsInvalidJson() {
        LeaveRequest leave = leave("事假", 2,
                LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 23, 18, 0));
        stubLeave(leave, 5, 0, 5);
        when(aiService.chat(anyString(), anyString())).thenReturn("抱歉，我无法完成该请求");

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getFallback()).isTrue();
        assertThat(view.getSummary()).isEqualTo("未发现明显风险，可按常规流程审批。");
        assertThat(view.getSuggestion()).isEqualTo("材料齐全、风险较低，建议通过。");
    }

    @Test
    @DisplayName("AI 返回字段缺失/空白：fallback=true")
    void shouldFallback_whenAiReturnsBlankFields() {
        stubReimbursement(reimbursement(new BigDecimal("2500"), "[\"a.png\"]"));
        when(aiService.chat(anyString(), anyString()))
                .thenReturn("{\"summary\":\"   \",\"suggestion\":\"同意\"}");

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getFallback()).isTrue();
        assertThat(view.getSuggestion()).isEqualTo("存在一定风险，建议核实关键信息后审批。");
        assertThat(view.getSummary()).startsWith("识别到 ");
    }

    @Test
    @DisplayName("AI 返回 ```json 围栏：能正确解析，不降级")
    void shouldParseFencedJson_whenAiReturnsMarkdown() {
        LeaveRequest leave = leave("事假", 2,
                LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 23, 18, 0));
        stubLeave(leave, 5, 0, 5);
        when(aiService.chat(anyString(), anyString())).thenReturn(
                "```json\n{\"summary\":\"围栏摘要\",\"suggestion\":\"围栏建议\"}\n```");

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getFallback()).isFalse();
        assertThat(view.getSummary()).isEqualTo("围栏摘要");
        assertThat(view.getSuggestion()).isEqualTo("围栏建议");
    }

    @Test
    @DisplayName("AI 文案超长：summary 截断到 80 字、suggestion 截断到 60 字")
    void shouldTruncate_whenAiTextTooLong() {
        LeaveRequest leave = leave("事假", 2,
                LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 23, 18, 0));
        stubLeave(leave, 5, 0, 5);
        String longText = "甲".repeat(120);
        when(aiService.chat(anyString(), anyString()))
                .thenReturn("{\"summary\":\"" + longText + "\",\"suggestion\":\"" + longText + "\"}");

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getFallback()).isFalse();
        assertThat(view.getSummary()).hasSize(80);
        assertThat(view.getSuggestion()).hasSize(60);
    }

    // ------------------------------------------------------------------
    // 权限 / 状态
    // ------------------------------------------------------------------

    @Test
    @DisplayName("非当前审批人且无 approval:override：403")
    void shouldReject403_whenNotAssigneeAndNoOverride() {
        LeaveRequest leave = leave("事假", 2,
                LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 23, 18, 0));
        stubLeave(leave, 5, 0, 5);
        when(approvalWorkflowService.canOverride(99L)).thenReturn(false);

        ApprovalAdviceRequest request = new ApprovalAdviceRequest();
        request.setTaskId(TASK_ID);

        assertThatThrownBy(() -> approvalAiService.advise(request, 99L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(403));
        verify(aiService, never()).chat(anyString(), anyString());
    }

    @Test
    @DisplayName("具备 approval:override 的管理员可研判非本人任务")
    void shouldAllowOverrideAdmin_whenNotAssignee() {
        LeaveRequest leave = leave("事假", 2,
                LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 23, 18, 0));
        stubLeave(leave, 5, 0, 5);
        when(approvalWorkflowService.canOverride(ADMIN_ID)).thenReturn(true);

        ApprovalAdviceRequest request = new ApprovalAdviceRequest();
        request.setTaskId(TASK_ID);
        ApprovalAdviceView view = approvalAiService.advise(request, ADMIN_ID);

        assertThat(view.getTaskId()).isEqualTo(TASK_ID);
        assertThat(view.getFallback()).isFalse();
    }

    @Test
    @DisplayName("已处理任务：400")
    void shouldReject400_whenTaskAlreadyHandled() {
        pendingTask.setStatus("APPROVED");
        when(approvalTaskMapper.selectById(TASK_ID)).thenReturn(pendingTask);
        when(approvalInstanceMapper.selectById(INSTANCE_ID))
                .thenReturn(instance("LEAVE", LEAVE_ID, 1, 1));

        ApprovalAdviceRequest request = new ApprovalAdviceRequest();
        request.setTaskId(TASK_ID);

        assertThatThrownBy(() -> approvalAiService.advise(request, APPROVER_ID))
                .isInstanceOf(BusinessException.class)
                .hasMessage("任务已被处理，请刷新后重试");
    }

    @Test
    @DisplayName("未来节点任务：400")
    void shouldReject400_whenTaskNotCurrentNode() {
        when(approvalInstanceMapper.selectById(INSTANCE_ID))
                .thenReturn(instance("LEAVE", LEAVE_ID, 2, 2));

        ApprovalAdviceRequest request = new ApprovalAdviceRequest();
        request.setTaskId(TASK_ID);

        assertThatThrownBy(() -> approvalAiService.advise(request, APPROVER_ID))
                .isInstanceOf(BusinessException.class)
                .hasMessage("该任务尚未轮到当前节点，暂不能研判");
    }

    @Test
    @DisplayName("taskId 为空：400")
    void shouldReject400_whenTaskIdMissing() {
        assertThatThrownBy(() -> approvalAiService.advise(null, APPROVER_ID))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请指定审批任务");
        assertThatThrownBy(() -> approvalAiService.advise(new ApprovalAdviceRequest(), APPROVER_ID))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请指定审批任务");
    }

    // ------------------------------------------------------------------
    // 畸形数据 / 上限 / 去重
    // ------------------------------------------------------------------

    @Test
    @DisplayName("附件 JSON 畸形：按 0 张处理，不抛 500")
    void shouldTreatMalformedAttachmentsAsZero() {
        Reimbursement reimbursement = reimbursement(new BigDecimal("2500"), "{not-a-json");
        stubReimbursement(reimbursement);

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("HIGH");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("大额报销未上传凭证"));
    }

    @Test
    @DisplayName("风险点去重且最多 8 条")
    void shouldDeduplicateAndLimitRiskPoints() {
        List<String> raw = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            raw.add("风险点 " + i);
        }
        raw.add("风险点 0");
        raw.add("  风险点 1  ");
        raw.add("   ");

        List<String> normalized = ApprovalAiService.normalizeRiskPoints(raw);

        assertThat(normalized).hasSize(8);
        assertThat(normalized).doesNotHaveDuplicates();
        assertThat(normalized.get(0)).isEqualTo("风险点 0");
        assertThat(normalized).containsExactly("风险点 0", "风险点 1", "风险点 2", "风险点 3",
                "风险点 4", "风险点 5", "风险点 6", "风险点 7");
    }

    @Test
    @DisplayName("逾期任务：增加 SLA 风险点")
    void shouldAddOverdueRisk_whenTaskPastDue() {
        LeaveRequest leave = leave("事假", 2,
                LocalDateTime.of(2026, 12, 22, 9, 0),
                LocalDateTime.of(2026, 12, 23, 18, 0));
        stubLeave(leave, 5, 0, 5);
        pendingTask.setDueAt(LocalDateTime.now().minusHours(2));

        ApprovalAdviceView view = adviseAsApprover();

        assertThat(view.getRiskLevel()).isEqualTo("MEDIUM");
        assertThat(view.getRiskPoints()).anyMatch(point -> point.contains("24 小时 SLA"));
    }
}
