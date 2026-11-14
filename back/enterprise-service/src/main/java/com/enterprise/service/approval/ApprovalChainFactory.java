package com.enterprise.service.approval;

import com.enterprise.common.exception.BusinessException;
import com.enterprise.entity.Department;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.DepartmentMapper;
import com.enterprise.mapper.SysUserMapper;
import com.enterprise.service.dto.ApprovalNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * WO-10A：审批链工厂。
 *
 * <p>按请假工作日 / 报销金额确定节点数，再按“部门主管 → 人事/财务 → 总经理”
 * 解析审批人；申请人本人命中的节点跳过；候选人缺失时用管理员兜底节点补齐。</p>
 *
 * <p>解析顺序与规则见施工单 4.1/4.2，禁止在 Controller 写死用户 ID。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApprovalChainFactory {

    public static final String NODE_MANAGER = "部门主管审批";
    public static final String NODE_HR = "人事审批";
    public static final String NODE_FINANCE = "财务审批";
    public static final String NODE_GM = "总经理审批";
    public static final String NODE_ADMIN = "管理员审批";

    public static final String PERMISSION_APPROVAL_ACT = "approval:act";
    public static final String ROLE_HR = "HR";
    public static final String ROLE_FINANCE = "FINANCE";
    public static final String ROLE_GM = "GM";
    public static final String ROLE_ADMIN = "ADMIN";

    private static final BigDecimal REIMB_LEVEL2 = new BigDecimal("2000");
    private static final BigDecimal REIMB_LEVEL3 = new BigDecimal("10000");

    private final SysUserMapper sysUserMapper;

    private final DepartmentMapper departmentMapper;

    /**
     * 请假审批链：1–3 天 1 级，4–7 天 2 级，8–15 天 3 级。
     */
    public List<ApprovalNode> buildLeaveChain(Long applicantId, int workdays) {
        int levels;
        if (workdays <= 3) {
            levels = 1;
        } else if (workdays <= 7) {
            levels = 2;
        } else {
            levels = 3;
        }
        return build(applicantId, levels, NODE_HR, ROLE_HR);
    }

    /**
     * 报销审批链：&lt;2000 1 级，2000–9999.99 2 级，&ge;10000 3 级。
     */
    public List<ApprovalNode> buildReimbursementChain(Long applicantId, BigDecimal amount) {
        BigDecimal value = amount == null ? BigDecimal.ZERO : amount;
        int levels;
        if (value.compareTo(REIMB_LEVEL2) < 0) {
            levels = 1;
        } else if (value.compareTo(REIMB_LEVEL3) < 0) {
            levels = 2;
        } else {
            levels = 3;
        }
        return build(applicantId, levels, NODE_FINANCE, ROLE_FINANCE);
    }

    private List<ApprovalNode> build(Long applicantId, int levels, String secondNodeName, String secondRole) {
        SysUser applicant = sysUserMapper.selectById(applicantId);
        if (applicant == null || applicant.getStatus() == null || applicant.getStatus() != 1) {
            throw new BusinessException("申请人不存在或已离职");
        }

        List<ApprovalNode> nodes = new ArrayList<>(levels);
        appendNode(nodes, NODE_MANAGER, resolveDepartmentManager(applicant), applicant);
        if (levels >= 2) {
            appendNode(nodes, secondNodeName, resolveRole(secondRole), applicant);
        }
        if (levels >= 3) {
            appendNode(nodes, NODE_GM, resolveRole(ROLE_GM), applicant);
        }

        // 全部节点被跳过（例如部门主管本人申请 1 级请假）→ 回退管理员审批
        if (nodes.isEmpty()) {
            SysUser admin = resolveRole(ROLE_ADMIN);
            if (admin == null || admin.getId().equals(applicant.getId())) {
                throw new BusinessException("无法确定审批人");
            }
            nodes.add(new ApprovalNode(null, NODE_ADMIN, admin.getId(), admin.getRealName()));
        }

        for (int i = 0; i < nodes.size(); i++) {
            nodes.get(i).setNodeNo(i + 1);
        }
        log.debug("生成审批链 applicantId={} levels={} actual={} nodes={}",
                applicantId, levels, nodes.size(), nodes.size());
        return nodes;
    }

    /**
     * 追加节点：
     * <ul>
     *   <li>候选人是申请人本人 → 跳过该节点；</li>
     *   <li>候选人缺失/无权限/离职 → 管理员兜底节点；</li>
     *   <li>兜底管理员仍是申请人本人 → 无法确定审批人。</li>
     * </ul>
     */
    private void appendNode(List<ApprovalNode> nodes, String nodeName, SysUser candidate, SysUser applicant) {
        if (candidate != null && candidate.getId().equals(applicant.getId())) {
            return;
        }
        if (candidate == null) {
            SysUser admin = resolveRole(ROLE_ADMIN);
            if (admin == null || admin.getId().equals(applicant.getId())) {
                throw new BusinessException("无法确定审批人");
            }
            nodes.add(new ApprovalNode(null, NODE_ADMIN, admin.getId(), admin.getRealName()));
            return;
        }
        nodes.add(new ApprovalNode(null, nodeName, candidate.getId(), candidate.getRealName()));
    }

    /**
     * 部门主管：申请人所属部门 manager_id 对应的在职用户，且具备 approval:act。
     */
    private SysUser resolveDepartmentManager(SysUser applicant) {
        if (applicant.getDepartmentId() == null) {
            return null;
        }
        Department department = departmentMapper.selectById(applicant.getDepartmentId());
        if (department == null || department.getManagerId() == null) {
            return null;
        }
        return validAssignee(department.getManagerId());
    }

    /**
     * 按角色取第一个在职、具备 approval:act 的用户。
     */
    private SysUser resolveRole(String roleCode) {
        SysUser user = sysUserMapper.selectFirstActiveUserByRoleCode(roleCode);
        if (user == null) {
            return null;
        }
        return validAssignee(user.getId());
    }

    /**
     * 校验候选审批人：在职（status=1）且具备 approval:act。
     */
    private SysUser validAssignee(Long userId) {
        if (userId == null) {
            return null;
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            return null;
        }
        if (sysUserMapper.countUserPermission(userId, PERMISSION_APPROVAL_ACT) <= 0) {
            return null;
        }
        return user;
    }
}
