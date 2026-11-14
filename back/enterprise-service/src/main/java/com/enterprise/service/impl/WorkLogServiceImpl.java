package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.enterprise.entity.WorkLog;
import com.enterprise.mapper.WorkLogMapper;
import com.enterprise.service.WorkLogService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class WorkLogServiceImpl extends ServiceImpl<WorkLogMapper, WorkLog> implements WorkLogService {

    @Override
    public IPage<WorkLog> getWorkLogPage(Integer pageNum, Integer pageSize, Long userId) {
        LambdaQueryWrapper<WorkLog> wrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            wrapper.eq(WorkLog::getUserId, userId);
        }
        wrapper.orderByDesc(WorkLog::getLogDate);
        Page<WorkLog> page = new Page<>(pageNum, pageSize);
        IPage<WorkLog> result = page(page, wrapper);
        log.debug("查询工作日志分页 pageNum={} pageSize={} userId={} total={}",
                pageNum, pageSize, userId, result.getTotal());
        return result;
    }
}
