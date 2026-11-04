package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.common.exception.BusinessException;
import com.enterprise.entity.ApprovalAction;
import com.enterprise.entity.ApprovalInstance;
import com.enterprise.entity.ApprovalTask;
import com.enterprise.entity.ApprovalTaskRow;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.entity.Reimbursement;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.ApprovalActionMapper;
import com.enterprise.mapper.ApprovalInstanceMapper;
import com.enterprise.mapper.ApprovalTaskMapper;
import com.enterprise.mapper.LeaveRequestMapper;
import com.enterprise.mapper.SysUserMapper;
import com.enterprise.service.ApprovalWorkflowService;
import com.enterprise.service.LeaveBalanceService;
import com.enterprise.service.LeaveRequestService;
import com.enterprise.service.ReimbursementService;
import com.enterprise.service.approval.ApprovalChainFactory;
import com.enterprise.service.approval.WorkdayCalculator;
import com.enterprise.service.dto.ApprovalActResult;
import com.enterprise.service.dto.ApprovalActionView;
import com.enterprise.service.dto.ApprovalInstanceView;
import com.enterprise.service.dto.ApprovalNode;
import com.enterprise.service.dto.ApprovalNodeView;
import com.enterprise.service.dto.ApprovalStats;
import com.enterprise.service.dto.ApprovalTaskView;
import com.enterprise.service.dto.ApprovalUserOption;
import com.enterprise.service.event.ApprovalFinalizedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * WO-10A：统一审批工作流实现。
 *
 * <p>关键约束：任务/实例推进全部使用条件更新并检查影响行数；最终事件通过
 * {@link ApplicationEventPublisher} 发布，由 AFTER_COMMIT 监听器转 MQ；请假额度
 * 只在最终通过时条件扣减，扣减失败回滚整个审批事务。</p>
 */
@Slf4j
@Service
public class ApprovalWorkflowServiceImpl implements ApprovalWorkflowService {

    public static final String BIZ_LEAVE = "LEAVE";
    public static final String BIZ_REIMBURSEMENT = "REIMBURSEMENT";

    static final String STATUS_RUNNING = "RUNNING";
    static final String STATUS_APPROVED = "APPROVED";
    static final String STATUS_REJECTED = "REJECTED";
    static final String TASK_PENDING = "PENDING";
    static final String TASK_APPROVED = "APPROVED";
    static final String TASK_REJECTED = "REJECTED";

    static final String BIZ_PENDING = "pending";
    static final String BIZ_APPROVED = "approved";
    static final String BIZ_REJECTED = "rejected";
    static final String BIZ_CANCELLED = "cancelled";

    private static final Set<String> LEAVE_TYPES = Set.of("年假", "事假", "病假");
    private static final BigDecimal MAX_REIMBURSEMENT = new BigDecimal("50000");
    private static final int MAX_PAGE_SIZE = 100;
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final ApprovalInstanceMapper approvalInstanceMapper;
    private final ApprovalTaskMapper approvalTaskMapper;
    private final ApprovalActionMapper approvalActionMapper;
    private final LeaveRequestMapper leaveRequestMapper;
    private final LeaveRequestService leaveRequestService;
    private final ReimbursementService reimbursementService;
    private final ApprovalChainFactory approvalChainFactory;
    private final LeaveBalanceService leaveBalanceService;
    private final SysUserMapper sysUserMapper;
    private final ApplicationEventPublisher eventPublisher;

    public ApprovalWorkflowServiceImpl(ApprovalInstanceMapper approvalInstanceMapper,
                                       ApprovalTaskMapper approvalTaskMapper,
                                       ApprovalActionMapper approvalActionMapper,
                                       LeaveRequestMapper leaveRequestMapper,
                                       LeaveRequestService leaveRequestService,
                                       ReimbursementService reimbursementService,
                                       ApprovalChainFactory approvalChainFactory,
                                       LeaveBalanceService leaveBalanceService,
                                       SysUserMapper sysUserMapper,
                                       ApplicationEventPublisher eventPublisher) {
        this.approvalInstanceMapper = approvalInstanceMapper;
        this.approvalTaskMapper = approvalTaskMapper;
        this.approvalActionMapper = approvalActionMapper;
        this.leaveRequestMapper = leaveRequestMapper;
        this.leaveRequestService = leaveRequestService;
        this.reimbursementService = reimbursementService;
        this.approvalChainFactory = approvalChainFactory;
        this.leaveBalanceService = leaveBalanceService;
        this.sysUserMapper = sysUserMapper;
        this.eventPublisher = eventPublisher;
    }

    // ------------------------------------------------------------------
    // 提交
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public ApprovalInstance submitLeave(LeaveRequest leaveRequest) {
        if (leaveRequest == null) {
            throw new BusinessException("请假申请不能为空");
        }
        Long applicantId = leaveRequest.getUserId();
        if (applicantId == null) {
            throw new BusinessException("请指定申请人");
        }
        SysUser applicant = requireActiveUser(applicantId);
        LocalDateTime start = leaveRequest.getStartDate();
        LocalDateTime end = leaveRequest.getEndDate();
        if (start == null || end == null) {
            throw new BusinessException("请假开始日期和结束日期不能为空");
        }
        if (end.isBefore(start)) {
            throw new BusinessException("结束日期不能早于开始日期");
        }
        if (start.getYear() != end.getYear()) {
            throw new BusinessException("请假日期不能跨年，请拆分申请");
        }
        int workdays = WorkdayCalculator.countWorkdays(start, end);
        if (workdays == 0) {
            throw new BusinessException("请假日期必须包含工作日");
        }
        if (workdays > 15) {
            throw new BusinessException("请假天数不能超过15天");
        }
        String leaveType = leaveRequest.getLeaveType();
        if (leaveType == null || !LEAVE_TYPES.contains(leaveType)) {
            throw new BusinessException("请假类型只能是年假、事假或病假");
        }
        if (leaveRequestMapper.countOverlap(applicantId, start, end) > 0) {
            throw new BusinessException("请假日期与已有申请重叠");
        }
        leaveBalanceService.checkAvailable(applicantId, start.getYear(), leaveType, workdays);

        List<ApprovalNode> chain = approvalChainFactory.buildLeaveChain(applicantId, workdays);
        leaveRequest.setUserId(applicantId);
        leaveRequest.setEmployeeName(applicant.getRealName());
        leaveRequest.setDays(workdays);
        leaveRequest.setStatus(BIZ_PENDING);
        leaveRequest.setApprovalNode(0);
        leaveRequest.setApprovalTotal(0);
        leaveRequestService.save(leaveRequest);

        ApprovalInstance instance = createInstance(BIZ_LEAVE, leaveRequest.getId(), applicantId, chain, applicant);
        leaveRequest.setApprovalNode(1);
        leaveRequest.setApprovalTotal(instance.getTotalNodes());
        // F4：进度更新失败必须回滚，不能留下“有实例但业务进度未写”的脏数据
        requireUpdated(leaveRequestService.updateById(leaveRequest));
        log.info("[approval] 请假提交 leaveId={} instanceId={} nodes={} days={}",
                leaveRequest.getId(), instance.getId(), instance.getTotalNodes(), workdays);
        return instance;
    }

    @Override
    @Transactional
    public ApprovalInstance submitReimbursement(Reimbursement reimbursement) {
        if (reimbursement == null) {
            throw new BusinessException("报销申请不能为空");
        }
        Long applicantId = reimbursement.getUserId();
        if (applicantId == null) {
            throw new BusinessException("请指定申请人");
        }
        SysUser applicant = requireActiveUser(applicantId);
        BigDecimal amount = reimbursement.getAmount();
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("金额必须大于 0");
        }
        if (amount.compareTo(MAX_REIMBURSEMENT) > 0) {
            throw new BusinessException("报销金额不能超过50000");
        }
        if (reimbursement.getType() != null && reimbursement.getType().length() > 50) {
            throw new BusinessException("报销类型长度不能超过50");
        }

        List<ApprovalNode> chain = approvalChainFactory.buildReimbursementChain(applicantId, amount);
        reimbursement.setUserId(applicantId);
        reimbursement.setEmployeeName(applicant.getRealName());
        reimbursement.setStatus(BIZ_PENDING);
        reimbursement.setApprovalNode(0);
        reimbursement.setApprovalTotal(0);
        reimbursementService.save(reimbursement);

        ApprovalInstance instance = createInstance(BIZ_REIMBURSEMENT, reimbursement.getId(), applicantId, chain, applicant);
        reimbursement.setApprovalNode(1);
        reimbursement.setApprovalTotal(instance.getTotalNodes());
        // F4：进度更新失败必须回滚
        requireUpdated(reimbursementService.updateById(reimbursement));
        log.info("[approval] 报销提交 reimbursementId={} instanceId={} nodes={} amount={}",
                reimbursement.getId(), instance.getId(), instance.getTotalNodes(), amount);
        return instance;
    }

    private ApprovalInstance createInstance(String bizType, Long bizId, Long applicantId,
                                            List<ApprovalNode> chain, SysUser applicant) {
        ApprovalInstance instance = new ApprovalInstance();
        instance.setBizType(bizType);
        instance.setBizId(bizId);
        instance.setApplicantId(applicantId);
        instance.setStatus(STATUS_RUNNING);
        instance.setCurrentNode(1);
        instance.setTotalNodes(chain.size());
        try {
            approvalInstanceMapper.insert(instance);
        } catch (DuplicateKeyException e) {
            throw new BusinessException("该申请已存在审批流程");
        }

        LocalDateTime now = LocalDateTime.now();
        for (ApprovalNode node : chain) {
            ApprovalTask task = new ApprovalTask();
            task.setInstanceId(instance.getId());
            task.setNodeNo(node.getNodeNo());
            task.setNodeName(node.getNodeName());
            task.setAssigneeId(node.getAssigneeId());
            task.setAssigneeName(node.getAssigneeName());
            task.setStatus(TASK_PENDING);
            // 只有首节点初始设置 24h SLA，后续节点在推进时设置
            task.setDueAt(node.getNodeNo() != null && node.getNodeNo() == 1 ? now.plusHours(24) : null);
            approvalTaskMapper.insert(task);
        }
        addAction(instance.getId(), null, null, "SUBMIT", applicantId,
                applicant == null ? null : applicant.getRealName(), null, null, null);
        return instance;
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    @Override
    public ApprovalInstance findByBiz(String bizType, Long bizId) {
        if (bizId == null) {
            return null;
        }
        return approvalInstanceMapper.selectByBiz(normalizeBizType(bizType), bizId);
    }

    @Override
    public IPage<ApprovalTaskView> pageMyTasks(Long userId, String scope, int pageNum, int pageSize) {
        if (userId == null) {
            throw new BusinessException(403, "未登录或用户信息缺失");
        }
        String normalizedScope = scope == null || scope.isBlank()
                ? "pending" : scope.trim().toLowerCase(Locale.ROOT);
        if (!"pending".equals(normalizedScope) && !"done".equals(normalizedScope)) {
            throw new BusinessException("scope 只能是 pending 或 done");
        }
        boolean pendingOnly = "pending".equals(normalizedScope);
        int num = Math.max(pageNum, 1);
        int size = Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);
        List<String> statuses = pendingOnly
                ? List.of(TASK_PENDING)
                : List.of(TASK_APPROVED, TASK_REJECTED);

        Page<ApprovalTaskRow> queryPage = new Page<>(num, size);
        IPage<ApprovalTaskRow> rows = approvalTaskMapper.selectMyTasks(queryPage, userId, statuses, pendingOnly);
        Page<ApprovalTaskView> result = new Page<>(rows.getCurrent(), rows.getSize(), rows.getTotal());
        List<ApprovalTaskView> views = new ArrayList<>();
        if (rows.getRecords() != null) {
            for (ApprovalTaskRow row : rows.getRecords()) {
                views.add(toTaskView(row, pendingOnly));
            }
        }
        result.setRecords(views);
        return result;
    }

    private ApprovalTaskView toTaskView(ApprovalTaskRow row, boolean pendingOnly) {
        ApprovalTaskView view = new ApprovalTaskView();
        view.setTaskId(row.getTaskId());
        view.setInstanceId(row.getInstanceId());
        view.setBizType(row.getBizType());
        view.setBizId(row.getBizId());
        view.setNodeNo(row.getNodeNo());
        view.setNodeName(row.getNodeName());
        view.setTaskStatus(row.getTaskStatus());
        view.setInstanceStatus(row.getInstanceStatus());
        view.setApplicantId(row.getApplicantId());
        view.setApplicantName(row.getApplicantName());
        view.setTitle(buildTitle(row));
        view.setSummary(buildSummary(row));
        view.setDueAt(row.getDueAt());
        view.setCreateTime(row.getCreateTime());
        view.setActedAt(row.getActedAt());
        boolean overdue = pendingOnly
                && TASK_PENDING.equals(row.getTaskStatus())
                && row.getDueAt() != null
                && row.getDueAt().isBefore(LocalDateTime.now());
        view.setOverdue(overdue);
        return view;
    }

    @Override
    public ApprovalInstanceView getInstanceView(String bizType, Long bizId, Long viewerId, boolean canOverride) {
        String type = normalizeBizType(bizType);
        ApprovalInstance instance = approvalInstanceMapper.selectByBiz(type, bizId);
        if (instance == null) {
            throw new BusinessException("该申请暂未生成审批流程");
        }
        List<ApprovalTask> tasks = safeList(approvalTaskMapper.selectByInstance(instance.getId()));
        List<ApprovalAction> actions = safeList(approvalActionMapper.selectByInstance(instance.getId()));
        assertVisible(instance, tasks, actions, viewerId, canOverride);

        ApprovalInstanceView view = new ApprovalInstanceView();
        view.setInstanceId(instance.getId());
        view.setBizType(instance.getBizType());
        view.setBizId(instance.getBizId());
        view.setStatus(instance.getStatus());
        view.setCurrentNode(instance.getCurrentNode());
        view.setTotalNodes(instance.getTotalNodes());
        view.setApplicantId(instance.getApplicantId());
        SysUser applicant = sysUserMapper.selectById(instance.getApplicantId());
        view.setApplicantName(applicant == null ? null : applicant.getRealName());

        List<ApprovalNodeView> nodes = new ArrayList<>();
        for (ApprovalTask task : tasks) {
            ApprovalNodeView node = new ApprovalNodeView();
            node.setNodeNo(task.getNodeNo());
            node.setNodeName(task.getNodeName());
            node.setAssigneeId(task.getAssigneeId());
            node.setAssigneeName(task.getAssigneeName());
            node.setStatus(task.getStatus());
            node.setComment(task.getComment());
            node.setActedAt(task.getActedAt());
            node.setDueAt(task.getDueAt());
            nodes.add(node);
        }
        view.setNodes(nodes);

        List<ApprovalActionView> actionViews = new ArrayList<>();
        for (ApprovalAction action : actions) {
            ApprovalActionView actionView = new ApprovalActionView();
            actionView.setNodeNo(action.getNodeNo());
            actionView.setAction(action.getAction());
            actionView.setOperatorId(action.getOperatorId());
            actionView.setOperatorName(action.getOperatorName());
            actionView.setComment(action.getComment());
            actionView.setCreateTime(action.getCreateTime());
            actionViews.add(actionView);
        }
        view.setActions(actionViews);

        if (BIZ_LEAVE.equals(instance.getBizType())) {
            LeaveRequest leave = leaveRequestService.getById(instance.getBizId());
            if (leave != null) {
                view.setBizStatus(leave.getStatus());
                view.setTitle(buildLeaveTitle(leave));
                view.setSummary(buildLeaveSummary(leave));
            }
        } else {
            Reimbursement reimbursement = reimbursementService.getById(instance.getBizId());
            if (reimbursement != null) {
                view.setBizStatus(reimbursement.getStatus());
                view.setTitle(buildReimbursementTitle(reimbursement));
                view.setSummary(buildReimbursementSummary(reimbursement));
            }
        }
        return view;
    }

    private void assertVisible(ApprovalInstance instance, List<ApprovalTask> tasks,
                               List<ApprovalAction> actions, Long viewerId, boolean canOverride) {
        if (viewerId == null) {
            throw new BusinessException(403, "未登录或用户信息缺失");
        }
        if (canOverride || viewerId.equals(instance.getApplicantId())) {
            return;
        }
        for (ApprovalTask task : tasks) {
            if (viewerId.equals(task.getAssigneeId())) {
                return;
            }
        }
        for (ApprovalAction action : actions) {
            if (viewerId.equals(action.getOperatorId()) || viewerId.equals(action.getFromAssigneeId())) {
                return;
            }
        }
        throw new BusinessException(403, "无权查看该审批流程");
    }

    @Override
    public ApprovalStats stats(Long userId) {
        if (userId == null) {
            throw new BusinessException(403, "未登录或用户信息缺失");
        }
        LocalDateTime now = LocalDateTime.now();
        long pending = approvalTaskMapper.countPending(userId);
        long overdue = approvalTaskMapper.countOverdue(userId, now);
        long doneToday = approvalTaskMapper.countDoneSince(userId, LocalDate.now().atStartOfDay());
        return new ApprovalStats(pending, overdue, doneToday);
    }

    @Override
    public List<ApprovalUserOption> assignees(Long taskId, Long userId) {
        if (userId == null) {
            throw new BusinessException(403, "未登录或用户信息缺失");
        }
        Long applicantId = null;
        Long currentAssigneeId = null;
        if (taskId != null) {
            ApprovalTask task = approvalTaskMapper.selectById(taskId);
            if (task == null) {
                throw new BusinessException("审批任务不存在");
            }
            if (!userId.equals(task.getAssigneeId())) {
                throw new BusinessException(403, "无权查看该任务的可转交人");
            }
            currentAssigneeId = task.getAssigneeId();
            ApprovalInstance instance = approvalInstanceMapper.selectById(task.getInstanceId());
            if (instance != null) {
                applicantId = instance.getApplicantId();
            }
        }
        List<ApprovalUserOption> options = new ArrayList<>();
        for (SysUser user : safeList(sysUserMapper.selectApprovalUsers())) {
            if (user.getId() == null) {
                continue;
            }
            if (user.getId().equals(userId) || user.getId().equals(applicantId)
                    || user.getId().equals(currentAssigneeId)) {
                continue;
            }
            options.add(new ApprovalUserOption(user.getId(), user.getRealName(), user.getPosition()));
        }
        return options;
    }

    @Override
    public boolean isRunning(String bizType, Long bizId) {
        ApprovalInstance instance = findByBiz(bizType, bizId);
        return instance != null && STATUS_RUNNING.equals(instance.getStatus());
    }

    @Override
    public boolean canOverride(Long userId) {
        return userId != null
                && sysUserMapper.countUserPermission(userId, "approval:override") > 0;
    }

    // ------------------------------------------------------------------
    // 审批 / 转交 / 撤销 / 兜底
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public ApprovalActResult act(Long taskId, Long userId, boolean approved, String comment) {
        if (taskId == null) {
            throw new BusinessException("审批任务不能为空");
        }
        if (userId == null) {
            throw new BusinessException(403, "未登录或用户信息缺失");
        }
        ApprovalTask task = approvalTaskMapper.selectById(taskId);
        if (task == null) {
            throw new BusinessException("审批任务不存在");
        }
        ApprovalInstance instance = approvalInstanceMapper.selectById(task.getInstanceId());
        if (instance == null) {
            throw new BusinessException("审批实例不存在");
        }
        return actInternal(instance, task, userId, approved, comment);
    }

    private ApprovalActResult actInternal(ApprovalInstance instance, ApprovalTask task,
                                          Long userId, boolean approved, String comment) {
        if (!STATUS_RUNNING.equals(instance.getStatus())) {
            throw new BusinessException("该审批流程已结束");
        }
        if (!TASK_PENDING.equals(task.getStatus())) {
            throw new BusinessException("任务已被处理，请刷新后重试");
        }
        if (!userId.equals(task.getAssigneeId())) {
            throw new BusinessException(403, "无权处理该审批任务");
        }
        if (!Objects.equals(instance.getCurrentNode(), task.getNodeNo())) {
            throw new BusinessException("任务已被处理，请刷新后重试");
        }
        String normalizedComment = normalizeComment(comment, approved);
        LocalDateTime now = LocalDateTime.now();

        int rows = approvalTaskMapper.markActed(task.getId(), userId,
                approved ? TASK_APPROVED : TASK_REJECTED, normalizedComment, now);
        if (rows == 0) {
            throw new BusinessException("任务已被处理，请刷新后重试");
        }
        addAction(instance.getId(), task.getId(), task.getNodeNo(),
                approved ? "APPROVE" : "REJECT", userId, task.getAssigneeName(),
                null, null, normalizedComment);

        ApprovalActResult result = new ApprovalActResult();
        result.setTaskId(task.getId());
        result.setInstanceId(instance.getId());
        result.setBizType(instance.getBizType());
        result.setBizId(instance.getBizId());

        if (approved) {
            if (task.getNodeNo() < instance.getTotalNodes()) {
                int nextNode = instance.getCurrentNode() + 1;
                int advanced = approvalInstanceMapper.advance(instance.getId(), instance.getCurrentNode(), nextNode);
                if (advanced == 0) {
                    throw new BusinessException("审批状态已变化，请刷新后重试");
                }
                approvalTaskMapper.activateNode(instance.getId(), nextNode, now.plusHours(24));
                updateBizProgress(instance, nextNode);
                ApprovalTask nextTask = approvalTaskMapper.selectByInstanceNode(instance.getId(), nextNode);
                result.setInstanceStatus(STATUS_RUNNING);
                result.setBizStatus(BIZ_PENDING);
                result.setFinalized(false);
                result.setNextAssigneeName(nextTask == null ? null : nextTask.getAssigneeName());
                log.info("[approval] 节点通过 taskId={} instanceId={} node={} next={}",
                        task.getId(), instance.getId(), task.getNodeNo(), nextNode);
                return result;
            }
            finishInstance(instance, STATUS_APPROVED, userId, normalizedComment);
            markBizFinal(instance, BIZ_APPROVED, userId, normalizedComment);
            publishFinalized(instance, userId, BIZ_APPROVED, normalizedComment);
            result.setInstanceStatus(STATUS_APPROVED);
            result.setBizStatus(BIZ_APPROVED);
            result.setFinalized(true);
            log.info("[approval] 最终通过 taskId={} instanceId={} bizType={} bizId={}",
                    task.getId(), instance.getId(), instance.getBizType(), instance.getBizId());
            return result;
        }

        finishInstance(instance, STATUS_REJECTED, userId, normalizedComment);
        approvalTaskMapper.skipPending(instance.getId(), "流程终止");
        addAction(instance.getId(), null, null, "SKIP", null, null, null, null, "流程终止");
        markBizFinal(instance, BIZ_REJECTED, userId, normalizedComment);
        publishFinalized(instance, userId, BIZ_REJECTED, normalizedComment);
        result.setInstanceStatus(STATUS_REJECTED);
        result.setBizStatus(BIZ_REJECTED);
        result.setFinalized(true);
        log.info("[approval] 驳回 taskId={} instanceId={} node={} bizType={} bizId={}",
                task.getId(), instance.getId(), task.getNodeNo(), instance.getBizType(), instance.getBizId());
        return result;
    }

    private void finishInstance(ApprovalInstance instance, String status, Long userId, String comment) {
        int finished = approvalInstanceMapper.finish(instance.getId(), instance.getCurrentNode(), status);
        if (finished == 0) {
            throw new BusinessException("审批状态已变化，请刷新后重试");
        }
        instance.setStatus(status);
    }

    @Override
    @Transactional
    public boolean tryActAsCurrentAssignee(String bizType, Long bizId, Long userId,
                                           boolean approved, String comment) {
        if (userId == null || bizId == null) {
            return false;
        }
        ApprovalInstance instance = approvalInstanceMapper.selectByBiz(normalizeBizType(bizType), bizId);
        if (instance == null || !STATUS_RUNNING.equals(instance.getStatus())) {
            return false;
        }
        ApprovalTask task = approvalTaskMapper.selectByInstanceNode(instance.getId(), instance.getCurrentNode());
        if (task == null || !TASK_PENDING.equals(task.getStatus()) || !userId.equals(task.getAssigneeId())) {
            return false;
        }
        actInternal(instance, task, userId, approved, comment);
        return true;
    }

    @Override
    @Transactional
    public void transfer(Long taskId, Long userId, Long toUserId, String comment) {
        if (taskId == null) {
            throw new BusinessException("审批任务不能为空");
        }
        if (toUserId == null) {
            throw new BusinessException("请选择转交人");
        }
        if (toUserId.equals(userId)) {
            throw new BusinessException("不能转交给自己");
        }
        ApprovalTask task = approvalTaskMapper.selectById(taskId);
        if (task == null) {
            throw new BusinessException("审批任务不存在");
        }
        ApprovalInstance instance = approvalInstanceMapper.selectById(task.getInstanceId());
        if (instance == null) {
            throw new BusinessException("审批实例不存在");
        }
        if (!STATUS_RUNNING.equals(instance.getStatus())) {
            throw new BusinessException("该审批流程已结束");
        }
        if (!TASK_PENDING.equals(task.getStatus())) {
            throw new BusinessException("任务已被处理，请刷新后重试");
        }
        if (!userId.equals(task.getAssigneeId())) {
            throw new BusinessException(403, "无权转交该审批任务");
        }
        // F1：只允许转交当前节点任务，防止未来节点审批人提前转交
        if (!Objects.equals(instance.getCurrentNode(), task.getNodeNo())) {
            throw new BusinessException("只能转交当前节点任务");
        }
        if (toUserId.equals(instance.getApplicantId())) {
            throw new BusinessException("不能转交给申请人");
        }
        SysUser target = sysUserMapper.selectById(toUserId);
        if (target == null || target.getStatus() == null || target.getStatus() != 1) {
            throw new BusinessException("转交对象不存在或已离职");
        }
        if (sysUserMapper.countUserPermission(toUserId, ApprovalChainFactory.PERMISSION_APPROVAL_ACT) <= 0) {
            throw new BusinessException("转交对象不具备审批权限");
        }
        int rows = approvalTaskMapper.reassign(taskId, userId, toUserId, target.getRealName());
        if (rows == 0) {
            throw new BusinessException("任务已被处理，请刷新后重试");
        }
        addAction(instance.getId(), taskId, task.getNodeNo(), "TRANSFER", userId,
                task.getAssigneeName(), userId, toUserId, comment);
        log.info("[approval] 转交 taskId={} from={} to={}", taskId, userId, toUserId);
    }

    @Override
    @Transactional
    public void cancelLeave(Long leaveId, Long userId, String comment) {
        if (leaveId == null || userId == null) {
            throw new BusinessException("请假记录不存在");
        }
        ApprovalInstance instance = approvalInstanceMapper.selectByBiz(BIZ_LEAVE, leaveId);
        if (instance == null) {
            throw new BusinessException("该申请暂未生成审批流程");
        }
        if (!userId.equals(instance.getApplicantId())) {
            throw new BusinessException(403, "无权撤销他人的请假申请");
        }
        if (!STATUS_RUNNING.equals(instance.getStatus())) {
            throw new BusinessException("该申请已结束，不能撤销");
        }
        if (!Objects.equals(instance.getCurrentNode(), 1)
                || approvalTaskMapper.countApproved(instance.getId()) > 0) {
            throw new BusinessException("已有审批通过，不能撤销");
        }
        int rows = approvalInstanceMapper.cancel(instance.getId());
        if (rows == 0) {
            throw new BusinessException("已有审批通过，不能撤销");
        }
        approvalTaskMapper.skipPending(instance.getId(), "用户撤销");
        addAction(instance.getId(), null, null, "CANCEL", userId, userName(userId), null, null, comment);

        LeaveRequest leaveRequest = leaveRequestService.getById(leaveId);
        if (leaveRequest == null) {
            throw new BusinessException("请假记录不存在");
        }
        leaveRequest.setStatus(BIZ_CANCELLED);
        leaveRequest.setApproverComment("用户撤销");
        // F4：取消状态更新失败必须回滚
        requireUpdated(leaveRequestService.updateById(leaveRequest));
        log.info("[approval] 撤销请假 leaveId={} instanceId={} userId={}", leaveId, instance.getId(), userId);
    }

    @Override
    @Transactional
    public boolean override(String bizType, Long bizId, boolean approved, String comment, Long adminId) {
        String type = normalizeBizType(bizType);
        ApprovalInstance instance = approvalInstanceMapper.selectByBiz(type, bizId);
        if (instance == null) {
            return false;
        }
        if (!canOverride(adminId)) {
            throw new BusinessException(403, "无权执行管理员兜底审批");
        }
        if (!STATUS_RUNNING.equals(instance.getStatus())) {
            throw new BusinessException("该审批流程已结束");
        }
        String normalizedComment = normalizeComment(comment, approved);
        String skipComment = approved ? "管理员兜底通过" : "管理员兜底驳回";
        approvalTaskMapper.skipPending(instance.getId(), skipComment);
        int rows = approvalInstanceMapper.finish(instance.getId(), instance.getCurrentNode(),
                approved ? STATUS_APPROVED : STATUS_REJECTED);
        if (rows == 0) {
            throw new BusinessException("审批状态已变化，请刷新后重试");
        }
        instance.setStatus(approved ? STATUS_APPROVED : STATUS_REJECTED);
        addAction(instance.getId(), null, instance.getCurrentNode(), "OVERRIDE", adminId,
                userName(adminId), null, null, normalizedComment);
        String bizStatus = approved ? BIZ_APPROVED : BIZ_REJECTED;
        markBizFinal(instance, bizStatus, adminId, normalizedComment);
        publishFinalized(instance, adminId, bizStatus, normalizedComment);
        log.info("[approval] 管理员兜底 instanceId={} bizType={} bizId={} status={} adminId={}",
                instance.getId(), type, bizId, bizStatus, adminId);
        return true;
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private void updateBizProgress(ApprovalInstance instance, int nextNode) {
        if (BIZ_LEAVE.equals(instance.getBizType())) {
            LeaveRequest leave = leaveRequestService.getById(instance.getBizId());
            if (leave != null) {
                leave.setApprovalNode(nextNode);
                leave.setApprovalTotal(instance.getTotalNodes());
                // F4：更新失败抛业务异常，触发整个审批事务回滚
                requireUpdated(leaveRequestService.updateById(leave));
            }
            return;
        }
        Reimbursement reimbursement = reimbursementService.getById(instance.getBizId());
        if (reimbursement != null) {
            reimbursement.setApprovalNode(nextNode);
            reimbursement.setApprovalTotal(instance.getTotalNodes());
            requireUpdated(reimbursementService.updateById(reimbursement));
        }
    }

    private void markBizFinal(ApprovalInstance instance, String bizStatus, Long approverId, String comment) {
        if (BIZ_LEAVE.equals(instance.getBizType())) {
            LeaveRequest leave = leaveRequestService.getById(instance.getBizId());
            if (leave == null) {
                throw new BusinessException("请假记录不存在");
            }
            if (!BIZ_PENDING.equals(leave.getStatus())) {
                throw new BusinessException("该申请已处理，请勿重复操作");
            }
            if (BIZ_APPROVED.equals(bizStatus)) {
                leaveBalanceService.deduct(leave.getUserId(), leave.getStartDate().getYear(),
                        leave.getLeaveType(), leave.getDays() == null ? 0 : leave.getDays());
            }
            leave.setStatus(bizStatus);
            leave.setApproverId(approverId);
            leave.setApproverComment(comment);
            leave.setApprovalNode(instance.getCurrentNode());
            leave.setApprovalTotal(instance.getTotalNodes());
            requireUpdated(leaveRequestService.updateById(leave));
            return;
        }
        Reimbursement reimbursement = reimbursementService.getById(instance.getBizId());
        if (reimbursement == null) {
            throw new BusinessException("报销记录不存在");
        }
        if (!BIZ_PENDING.equals(reimbursement.getStatus())) {
            throw new BusinessException("该申请已处理，请勿重复操作");
        }
        reimbursement.setStatus(bizStatus);
        reimbursement.setApproverId(approverId);
        reimbursement.setApproverComment(comment);
        reimbursement.setApprovalNode(instance.getCurrentNode());
        reimbursement.setApprovalTotal(instance.getTotalNodes());
        requireUpdated(reimbursementService.updateById(reimbursement));
    }

    /**
     * F4：审批状态更新结果校验。MyBatis-Plus updateById 在记录不存在/并发删除时返回 false，
     * 必须抛业务异常让事务回滚，不能静默成功。
     */
    private void requireUpdated(boolean updated) {
        if (!updated) {
            throw new BusinessException("审批状态更新失败，请重试");
        }
    }

    private void publishFinalized(ApprovalInstance instance, Long approverId, String bizStatus, String comment) {
        eventPublisher.publishEvent(new ApprovalFinalizedEvent(instance.getBizType(), instance.getBizId(),
                instance.getApplicantId(), approverId, bizStatus, comment));
    }

    private void addAction(Long instanceId, Long taskId, Integer nodeNo, String action,
                           Long operatorId, String operatorName, Long fromAssigneeId,
                           Long toAssigneeId, String comment) {
        ApprovalAction approvalAction = new ApprovalAction();
        approvalAction.setInstanceId(instanceId);
        approvalAction.setTaskId(taskId);
        approvalAction.setNodeNo(nodeNo);
        approvalAction.setAction(action);
        approvalAction.setOperatorId(operatorId);
        approvalAction.setOperatorName(operatorName);
        approvalAction.setFromAssigneeId(fromAssigneeId);
        approvalAction.setToAssigneeId(toAssigneeId);
        approvalAction.setComment(truncate(comment));
        approvalActionMapper.insert(approvalAction);
    }

    private SysUser requireActiveUser(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            throw new BusinessException("申请人不存在或已离职");
        }
        return user;
    }

    private String userName(Long userId) {
        SysUser user = userId == null ? null : sysUserMapper.selectById(userId);
        return user == null ? null : user.getRealName();
    }

    private String normalizeComment(String comment, boolean approved) {
        String trimmed = comment == null ? null : comment.trim();
        if (!approved && (trimmed == null || trimmed.length() < 2)) {
            throw new BusinessException("驳回意见不能少于2个字");
        }
        return truncate(trimmed);
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 500 ? value.substring(0, 500) : value;
    }

    private String normalizeBizType(String bizType) {
        if (bizType == null) {
            throw new BusinessException("业务类型不能为空");
        }
        String type = bizType.trim().toUpperCase(Locale.ROOT);
        if (!BIZ_LEAVE.equals(type) && !BIZ_REIMBURSEMENT.equals(type)) {
            throw new BusinessException("业务类型只支持 LEAVE 或 REIMBURSEMENT");
        }
        return type;
    }

    private <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private String buildTitle(ApprovalTaskRow row) {
        if (BIZ_LEAVE.equals(row.getBizType())) {
            return (StringUtils.hasText(row.getLeaveType()) ? row.getLeaveType() : "请假")
                    + " " + (row.getLeaveDays() == null ? 0 : row.getLeaveDays()) + " 天";
        }
        String prefix = StringUtils.hasText(row.getReimbType()) ? row.getReimbType() : "报销";
        return prefix + " " + formatAmount(row.getReimbAmount()) + " 元";
    }

    private String buildSummary(ApprovalTaskRow row) {
        if (BIZ_LEAVE.equals(row.getBizType())) {
            return formatDate(row.getLeaveStartDate()) + " 至 " + formatDate(row.getLeaveEndDate())
                    + " · " + (row.getLeaveDays() == null ? 0 : row.getLeaveDays()) + " 天";
        }
        return "报销金额 ￥" + formatAmount(row.getReimbAmount())
                + " · " + (StringUtils.hasText(row.getReimbType()) ? row.getReimbType() : "其他");
    }

    private String buildLeaveTitle(LeaveRequest leave) {
        return (StringUtils.hasText(leave.getLeaveType()) ? leave.getLeaveType() : "请假")
                + " " + (leave.getDays() == null ? 0 : leave.getDays()) + " 天";
    }

    private String buildLeaveSummary(LeaveRequest leave) {
        return formatDate(leave.getStartDate()) + " 至 " + formatDate(leave.getEndDate())
                + " · " + (leave.getDays() == null ? 0 : leave.getDays()) + " 天";
    }

    private String buildReimbursementTitle(Reimbursement reimbursement) {
        String prefix = StringUtils.hasText(reimbursement.getType()) ? reimbursement.getType() : "报销";
        return prefix + " " + formatAmount(reimbursement.getAmount()) + " 元";
    }

    private String buildReimbursementSummary(Reimbursement reimbursement) {
        return "报销金额 ￥" + formatAmount(reimbursement.getAmount())
                + " · " + (StringUtils.hasText(reimbursement.getType()) ? reimbursement.getType() : "其他");
    }

    private String formatDate(LocalDateTime dateTime) {
        return dateTime == null ? "-" : dateTime.toLocalDate().format(DATE_FORMATTER);
    }

    private String formatAmount(BigDecimal amount) {
        return amount == null ? "0.00" : amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
