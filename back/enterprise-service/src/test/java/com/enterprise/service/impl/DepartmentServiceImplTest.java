package com.enterprise.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.entity.Department;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.DepartmentMapper;
import com.enterprise.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-09：部门服务纯单元测试（启用列表 + 人数 / 详情 / 人数统计）。
 */
@ExtendWith(MockitoExtension.class)
class DepartmentServiceImplTest {

    @Mock
    private DepartmentMapper departmentMapper;

    @Mock
    private SysUserMapper sysUserMapper;

    private DepartmentServiceImpl departmentService;

    @BeforeAll
    static void initMybatisPlusMetadata() {
        MybatisPlusTestSupport.initTableInfo(Department.class, SysUser.class);
    }

    @BeforeEach
    void setUp() {
        departmentService = new DepartmentServiceImpl();
        ReflectionTestUtils.setField(departmentService, "baseMapper", departmentMapper);
        ReflectionTestUtils.setField(departmentService, "sysUserMapper", sysUserMapper);
    }

    private Department department(Long id, String name) {
        Department department = new Department();
        department.setId(id);
        department.setName(name);
        department.setStatus(1);
        department.setSortOrder(id.intValue());
        return department;
    }

    @Test
    @DisplayName("listEnabledWithCount 返回部门列表并按在职人数填充 employeeCount")
    void shouldFillEmployeeCount_whenListEnabledWithCount() {
        Department first = department(1L, "研发部");
        Department second = department(2L, "市场部");
        when(departmentMapper.selectList(any())).thenReturn(List.of(first, second));
        when(sysUserMapper.selectCount(any())).thenReturn(3L, 0L);

        List<Department> result = departmentService.listEnabledWithCount();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getName()).isEqualTo("研发部");
        assertThat(result.get(0).getEmployeeCount()).isEqualTo(3);
        assertThat(result.get(1).getName()).isEqualTo("市场部");
        assertThat(result.get(1).getEmployeeCount()).isZero();
        verify(sysUserMapper, org.mockito.Mockito.times(2)).selectCount(any());
    }

    @Test
    @DisplayName("getDepartmentDetail 命中时返回部门实体")
    void shouldReturnDepartment_whenGetDepartmentDetailExists() {
        Department department = department(10L, "财务部");
        when(departmentMapper.selectById(10L)).thenReturn(department);

        assertThat(departmentService.getDepartmentDetail(10L)).isSameAs(department);
        verify(departmentMapper).selectById(10L);
    }

    @Test
    @DisplayName("getDepartmentDetail 不存在时返回 null")
    void shouldReturnNull_whenGetDepartmentDetailMissing() {
        when(departmentMapper.selectById(404L)).thenReturn(null);

        assertThat(departmentService.getDepartmentDetail(404L)).isNull();
    }

    @Test
    @DisplayName("countActiveEmployees 部门 ID 为 null 时返回 0 且不查用户表")
    void shouldReturnZero_whenDepartmentIdIsNull() {
        assertThat(departmentService.countActiveEmployees(null)).isZero();

        verifyNoInteractions(sysUserMapper);
    }

    @Test
    @DisplayName("countActiveEmployees 查询在职人数并转成 int")
    void shouldReturnActiveEmployeeCount_whenDepartmentIdPresent() {
        when(sysUserMapper.selectCount(any())).thenReturn(7L);

        assertThat(departmentService.countActiveEmployees(3L)).isEqualTo(7);
        verify(sysUserMapper).selectCount(any());
    }

    @Test
    @DisplayName("refreshEmployeeCount 部门 ID 为 null 时不更新")
    void shouldDoNothing_whenRefreshEmployeeCountWithNullId() {
        departmentService.refreshEmployeeCount(null);

        verify(departmentMapper, never()).updateById(any());
        verifyNoInteractions(sysUserMapper);
    }

    @Test
    @DisplayName("getDepartmentPage 透传分页结果")
    void shouldReturnPage_whenGetDepartmentPage() {
        Department department = department(1L, "研发部");
        Page<Department> page = new Page<>(1, 10);
        page.setRecords(List.of(department));
        page.setTotal(1);
        when(departmentMapper.selectPage(any(), any())).thenReturn(page);

        var result = departmentService.getDepartmentPage(1, 10, "研");

        assertThat(result.getTotal()).isEqualTo(1);
        assertThat(result.getRecords()).containsExactly(department);
    }
}
