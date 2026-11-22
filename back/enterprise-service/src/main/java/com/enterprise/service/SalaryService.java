package com.enterprise.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.enterprise.entity.Salary;

public interface SalaryService extends IService<Salary> {

    IPage<Salary> getSalaryPage(Integer pageNum, Integer pageSize, Long userId, String month);
}
