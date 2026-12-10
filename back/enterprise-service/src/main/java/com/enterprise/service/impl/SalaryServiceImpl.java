package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.enterprise.entity.Salary;
import com.enterprise.mapper.SalaryMapper;
import com.enterprise.service.SalaryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Slf4j
@Service
public class SalaryServiceImpl extends ServiceImpl<SalaryMapper, Salary> implements SalaryService {

    @Override
    public IPage<Salary> getSalaryPage(Integer pageNum, Integer pageSize, Long userId, String month) {
        LambdaQueryWrapper<Salary> wrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            wrapper.eq(Salary::getUserId, userId);
        }
        if (StringUtils.hasText(month)) {
            wrapper.eq(Salary::getMonth, month);
        }
        wrapper.orderByDesc(Salary::getMonth);
        Page<Salary> page = new Page<>(pageNum, pageSize);
        IPage<Salary> result = page(page, wrapper);
        log.debug("查询工资分页 pageNum={} pageSize={} userId={} month={} total={}",
                pageNum, pageSize, userId, month, result.getTotal());
        return result;
    }
}
