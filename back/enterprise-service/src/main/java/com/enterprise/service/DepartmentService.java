package com.enterprise.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.enterprise.entity.Department;

import java.util.List;

public interface DepartmentService extends IService<Department> {

    IPage<Department> getDepartmentPage(Integer pageNum, Integer pageSize, String name);

    /**
     * 部门启用列表（含在职人数），按 sortOrder 升序；WO-05 起由 Redis 缓存。
     */
    List<Department> listEnabledWithCount();

    /**
     * 部门详情；WO-05 起由 Redis 缓存。
     */
    Department getDepartmentDetail(Long id);

    int countActiveEmployees(Long departmentId);

    void refreshEmployeeCount(Long departmentId);

    void refreshAllEmployeeCounts();
}
