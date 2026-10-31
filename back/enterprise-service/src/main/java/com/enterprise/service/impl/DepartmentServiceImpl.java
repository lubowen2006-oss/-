package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.enterprise.entity.Department;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.DepartmentMapper;
import com.enterprise.mapper.SysUserMapper;
import com.enterprise.service.DepartmentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
public class DepartmentServiceImpl extends ServiceImpl<DepartmentMapper, Department> implements DepartmentService {

    @Autowired
    private SysUserMapper sysUserMapper;

    @Override
    public IPage<Department> getDepartmentPage(Integer pageNum, Integer pageSize, String name) {
        LambdaQueryWrapper<Department> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(name)) {
            wrapper.like(Department::getName, name);
        }
        wrapper.orderByAsc(Department::getSortOrder);
        Page<Department> page = new Page<>(pageNum, pageSize);
        return page(page, wrapper);
    }

    /**
     * 部门启用列表（含在职人数）。缓存 10 分钟，key=ent:cache:departmentList:enabled。
     * 返回可序列化的 ArrayList，避免 Redis 多态反序列化问题。
     */
    @Override
    @Cacheable(cacheNames = "departmentList", key = "'enabled'")
    public List<Department> listEnabledWithCount() {
        log.debug("[cache-miss] departmentList");
        LambdaQueryWrapper<Department> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Department::getStatus, 1)
                .orderByAsc(Department::getSortOrder);
        List<Department> list = new ArrayList<>(list(wrapper));
        list.forEach(dept -> dept.setEmployeeCount(countActiveEmployees(dept.getId())));
        return list;
    }

    /**
     * 部门详情。缓存 30 分钟，key=ent:cache:departmentDetail:{id}。
     */
    @Override
    @Cacheable(cacheNames = "departmentDetail", key = "#id.toString()", unless = "#result == null")
    public Department getDepartmentDetail(Long id) {
        log.debug("[cache-miss] departmentDetail id={}", id);
        return getById(id);
    }

    @Override
    public int countActiveEmployees(Long departmentId) {
        if (departmentId == null) {
            return 0;
        }
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysUser::getDepartmentId, departmentId)
                .eq(SysUser::getStatus, 1);
        return Math.toIntExact(sysUserMapper.selectCount(wrapper));
    }

    /**
     * 刷新部门人数；用户增删改/状态变化都会走到这里，因此顺带失效部门列表缓存。
     */
    @Override
    @CacheEvict(cacheNames = "departmentList", allEntries = true)
    public void refreshEmployeeCount(Long departmentId) {
        if (departmentId == null) {
            return;
        }
        Department department = new Department();
        department.setId(departmentId);
        department.setEmployeeCount(countActiveEmployees(departmentId));
        updateById(department);
        log.debug("刷新部门人数 departmentId={} count={}", departmentId, department.getEmployeeCount());
    }

    @Override
    @CacheEvict(cacheNames = "departmentList", allEntries = true)
    public void refreshAllEmployeeCounts() {
        list().forEach(dept -> refreshEmployeeCount(dept.getId()));
    }
}
