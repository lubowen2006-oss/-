package com.enterprise.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.entity.Department;
import com.enterprise.service.DepartmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Slf4j
@Tag(name = "部门管理", description = "部门列表、分页查询、新增、更新与删除")
@PreAuthorize("hasAuthority('department:manage')")
@RestController
@RequestMapping("/api/department")
public class DepartmentAdminController {

    @Autowired
    private DepartmentService departmentService;

    /**
     * 分页查询部门
     */
    @Operation(summary = "分页查询部门", description = "按部门名称模糊查询，结果附带各部门在职人数")
    @GetMapping("/page")
    public Result<?> getDepartmentPage(
            @Parameter(description = "页码", example = "1") @RequestParam(defaultValue = "1") Integer pageNum,
            @Parameter(description = "每页条数", example = "10") @RequestParam(defaultValue = "10") Integer pageSize,
            @Parameter(description = "部门名称，模糊匹配") @RequestParam(required = false) String name) {
        IPage<Department> result = departmentService.getDepartmentPage(pageNum, pageSize, name);
        result.getRecords().forEach(dept ->
                dept.setEmployeeCount(departmentService.countActiveEmployees(dept.getId())));
        log.debug("分页查询部门 pageNum={} pageSize={} total={}", pageNum, pageSize, result.getTotal());
        return Result.success(result);
    }

    /**
     * 新增部门
     */
    @Operation(summary = "新增部门", description = "管理员专属；新增部门自动置为启用状态")
    @CacheEvict(cacheNames = {"departmentList", "departmentDetail"}, allEntries = true)
    @PostMapping("/add")
    public Result<?> addDepartment(@RequestBody Department department) {
        department.setStatus(1);
        departmentService.save(department);
        log.info("新增部门成功 departmentId={} name={}", department.getId(), department.getName());
        return Result.success("添加成功", null);
    }

    /**
     * 更新部门
     */
    @Operation(summary = "更新部门", description = "管理员专属；按 id 更新部门信息")
    @CacheEvict(cacheNames = {"departmentList", "departmentDetail"}, allEntries = true)
    @PutMapping("/update")
    public Result<?> updateDepartment(@RequestBody Department department) {
        departmentService.updateById(department);
        log.info("更新部门成功 departmentId={} name={}", department.getId(), department.getName());
        return Result.success("更新成功", null);
    }

    /**
     * 删除部门
     */
    @Operation(summary = "删除部门", description = "管理员专属；部门下仍有员工时拒绝删除")
    @CacheEvict(cacheNames = {"departmentList", "departmentDetail"}, allEntries = true)
    @DeleteMapping("/delete/{id}")
    public Result<?> deleteDepartment(@Parameter(description = "部门 ID", example = "1") @PathVariable Long id) {
        int employeeCount = departmentService.countActiveEmployees(id);
        if (employeeCount > 0) {
            log.warn("删除部门被拒绝：部门下仍有员工 departmentId={} employeeCount={}", id, employeeCount);
            return Result.error("该部门下还有 " + employeeCount + " 名员工，无法删除");
        }
        departmentService.removeById(id);
        log.info("删除部门 departmentId={}", id);
        return Result.success("删除成功", null);
    }
}
