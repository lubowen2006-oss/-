package com.enterprise.controller.shared;

import com.enterprise.common.Result;
import com.enterprise.entity.Department;
import com.enterprise.service.DepartmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@Tag(name = "部门管理", description = "部门列表、分页查询、新增、更新与删除")
@RestController
@RequestMapping("/api/department")
public class DepartmentQueryController {

    @Autowired
    private DepartmentService departmentService;

    /**
     * 获取所有部门列表（WO-05：含在职人数，走 Redis 缓存）
     */
    @Operation(summary = "获取部门列表", description = "返回全部启用部门，按 sortOrder 升序，并附带各部门在职人数")
    @GetMapping("/list")
    public Result<?> getDepartmentList() {
        List<Department> list = departmentService.listEnabledWithCount();
        log.debug("查询部门列表 count={}", list.size());
        return Result.success(list);
    }

    /**
     * 获取部门详情（WO-05：走 Redis 缓存）
     */
    @Operation(summary = "获取部门详情", description = "按 id 查询单个部门")
    @GetMapping("/{id}")
    public Result<?> getDepartmentById(@Parameter(description = "部门 ID", example = "1") @PathVariable Long id) {
        Department department = departmentService.getDepartmentDetail(id);
        log.debug("查询部门详情 departmentId={} found={}", id, department != null);
        return Result.success(department);
    }
}
