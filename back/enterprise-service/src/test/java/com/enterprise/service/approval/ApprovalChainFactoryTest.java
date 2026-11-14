package com.enterprise.service.approval;

import com.enterprise.common.exception.BusinessException;
import com.enterprise.entity.Department;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.DepartmentMapper;
import com.enterprise.mapper.SysUserMapper;
import com.enterprise.service.dto.ApprovalNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;

/**
 * WO-10A：审批链工厂测试（节点数边界、申请人跳过、管理员回退、缺角色兜底）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApprovalChainFactoryTest {

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private DepartmentMapper departmentMapper;

    private ApprovalChainFactory factory;

    private SysUser zhangwei;
    private SysUser liming;
    private SysUser liuxia;
    private SysUser chenjing;
    private SysUser zhaoming;
    private SysUser wangfang;

    @BeforeEach
    void setUp() {
        factory = new ApprovalChainFactory(sysUserMapper, departmentMapper);
        zhangwei = user(3L, "张伟", 1L, 1);
        liming = user(2L, "李明", 1L, 1);
        liuxia = user(4L, "刘霞", 3L, 1);
        chenjing = user(5L, "陈静", 4L, 1);
        zhaoming = user(6L, "赵明", null, 1);
        wangfang = user(1L, "王芳", null, 1);

        stubUser(zhangwei);
        stubUser(liming);
        stubUser(liuxia);
        stubUser(chenjing);
        stubUser(zhaoming);
        stubUser(wangfang);
        stubDepartment(1L, 2L);
        stubDepartment(3L, 4L);
        stubDepartment(4L, 5L);

        lenient().when(sysUserMapper.selectFirstActiveUserByRoleCode("HR")).thenReturn(liuxia);
        lenient().when(sysUserMapper.selectFirstActiveUserByRoleCode("FINANCE")).thenReturn(chenjing);
        lenient().when(sysUserMapper.selectFirstActiveUserByRoleCode("GM")).thenReturn(zhaoming);
        lenient().when(sysUserMapper.selectFirstActiveUserByRoleCode("ADMIN")).thenReturn(wangfang);
        lenient().when(sysUserMapper.countUserPermission(anyLong(), anyString())).thenReturn(1L);
    }

    private SysUser user(Long id, String name, Long departmentId, Integer status) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setRealName(name);
        user.setDepartmentId(departmentId);
        user.setStatus(status);
        return user;
    }

    private void stubUser(SysUser user) {
        lenient().when(sysUserMapper.selectById(user.getId())).thenReturn(user);
    }

    private void stubDepartment(Long id, Long managerId) {
        Department department = new Department();
        department.setId(id);
        department.setManagerId(managerId);
        lenient().when(departmentMapper.selectById(id)).thenReturn(department);
    }

    @Test
    @DisplayName("请假 3 天：1 级，部门主管审批")
    void shouldBuildOneLevel_whenLeaveThreeDays() {
        List<ApprovalNode> nodes = factory.buildLeaveChain(3L, 3);

        assertThat(nodes).hasSize(1);
        assertThat(nodes.get(0).getNodeNo()).isEqualTo(1);
        assertThat(nodes.get(0).getNodeName()).isEqualTo("部门主管审批");
        assertThat(nodes.get(0).getAssigneeId()).isEqualTo(2L);
        assertThat(nodes.get(0).getAssigneeName()).isEqualTo("李明");
    }

    @Test
    @DisplayName("请假 4 天/7 天：2 级，部门主管 → 人事")
    void shouldBuildTwoLevels_whenLeaveFourToSevenDays() {
        List<ApprovalNode> four = factory.buildLeaveChain(3L, 4);
        List<ApprovalNode> seven = factory.buildLeaveChain(3L, 7);

        assertThat(four).hasSize(2);
        assertThat(four.get(1).getNodeName()).isEqualTo("人事审批");
        assertThat(four.get(1).getAssigneeId()).isEqualTo(4L);
        assertThat(seven).hasSize(2);
        assertThat(seven.get(1).getNodeName()).isEqualTo("人事审批");
    }

    @Test
    @DisplayName("请假 8 天：3 级，部门主管 → 人事 → 总经理")
    void shouldBuildThreeLevels_whenLeaveEightDays() {
        List<ApprovalNode> nodes = factory.buildLeaveChain(3L, 8);

        assertThat(nodes).hasSize(3);
        assertThat(nodes).extracting(ApprovalNode::getNodeName)
                .containsExactly("部门主管审批", "人事审批", "总经理审批");
        assertThat(nodes).extracting(ApprovalNode::getNodeNo).containsExactly(1, 2, 3);
        assertThat(nodes.get(2).getAssigneeId()).isEqualTo(6L);
    }

    @Test
    @DisplayName("报销 1999.99：1 级")
    void shouldBuildOneLevel_whenAmountBelow2000() {
        assertThat(factory.buildReimbursementChain(3L, new BigDecimal("1999.99"))).hasSize(1);
    }

    @Test
    @DisplayName("报销 2000 / 9999.99：2 级，财务审批")
    void shouldBuildTwoLevels_whenAmountBetween2000And9999() {
        List<ApprovalNode> boundary = factory.buildReimbursementChain(3L, new BigDecimal("2000"));
        List<ApprovalNode> upper = factory.buildReimbursementChain(3L, new BigDecimal("9999.99"));

        assertThat(boundary).hasSize(2);
        assertThat(boundary.get(1).getNodeName()).isEqualTo("财务审批");
        assertThat(boundary.get(1).getAssigneeId()).isEqualTo(5L);
        assertThat(upper).hasSize(2);
    }

    @Test
    @DisplayName("报销 10000：3 级，部门主管 → 财务 → 总经理")
    void shouldBuildThreeLevels_whenAmountAtLeast10000() {
        List<ApprovalNode> nodes = factory.buildReimbursementChain(3L, new BigDecimal("10000"));

        assertThat(nodes).hasSize(3);
        assertThat(nodes).extracting(ApprovalNode::getNodeName)
                .containsExactly("部门主管审批", "财务审批", "总经理审批");
    }

    @Test
    @DisplayName("申请人=部门主管：跳过 L1，1 级请假回退管理员审批")
    void shouldSkipManagerNodeAndFallbackToAdmin_whenApplicantIsManager() {
        List<ApprovalNode> nodes = factory.buildLeaveChain(2L, 2);

        assertThat(nodes).hasSize(1);
        assertThat(nodes.get(0).getNodeName()).isEqualTo("管理员审批");
        assertThat(nodes.get(0).getAssigneeId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("所有节点都被跳过：回退管理员审批")
    void shouldFallbackToAdmin_whenAllNodesSkipped() {
        // 刘霞是人事部主管 + HR，2 级请假的 L1/L2 都是本人
        List<ApprovalNode> nodes = factory.buildLeaveChain(4L, 5);

        assertThat(nodes).hasSize(1);
        assertThat(nodes.get(0).getNodeName()).isEqualTo("管理员审批");
        assertThat(nodes.get(0).getAssigneeId()).isEqualTo(1L);
        assertThat(nodes.get(0).getNodeNo()).isEqualTo(1);
    }

    @Test
    @DisplayName("管理员本人申请且无法分配审批人：提交失败")
    void shouldThrow_whenAdminAppliesAndNoAssignee() {
        assertThatThrownBy(() -> factory.buildLeaveChain(1L, 2))
                .isInstanceOf(BusinessException.class)
                .hasMessage("无法确定审批人");
    }

    @Test
    @DisplayName("缺少人事角色：该节点用管理员兜底")
    void shouldFallbackToAdmin_whenRoleMissing() {
        lenient().when(sysUserMapper.selectFirstActiveUserByRoleCode("HR")).thenReturn(null);

        List<ApprovalNode> nodes = factory.buildLeaveChain(3L, 5);

        assertThat(nodes).hasSize(2);
        assertThat(nodes.get(0).getNodeName()).isEqualTo("部门主管审批");
        assertThat(nodes.get(1).getNodeName()).isEqualTo("管理员审批");
        assertThat(nodes.get(1).getNodeNo()).isEqualTo(2);
    }

    @Test
    @DisplayName("部门主管不具备 approval:act：L1 用管理员兜底")
    void shouldFallbackToAdmin_whenManagerLacksPermission() {
        lenient().when(sysUserMapper.countUserPermission(eq(2L), anyString())).thenReturn(0L);

        List<ApprovalNode> nodes = factory.buildLeaveChain(3L, 2);

        assertThat(nodes).hasSize(1);
        assertThat(nodes.get(0).getNodeName()).isEqualTo("管理员审批");
    }

    @Test
    @DisplayName("申请人无部门：L1 直接用管理员兜底")
    void shouldFallbackToAdmin_whenApplicantHasNoDepartment() {
        SysUser newcomer = user(9L, "新人", null, 1);
        stubUser(newcomer);

        List<ApprovalNode> nodes = factory.buildReimbursementChain(9L, new BigDecimal("100"));

        assertThat(nodes).hasSize(1);
        assertThat(nodes.get(0).getNodeName()).isEqualTo("管理员审批");
        assertThat(nodes.get(0).getAssigneeId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("申请人不存在：抛业务异常")
    void shouldThrow_whenApplicantMissing() {
        lenient().when(sysUserMapper.selectById(404L)).thenReturn(null);

        assertThatThrownBy(() -> factory.buildLeaveChain(404L, 2))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("申请人不存在");
    }
}
