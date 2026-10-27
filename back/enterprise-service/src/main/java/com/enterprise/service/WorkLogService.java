package com.enterprise.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.enterprise.entity.WorkLog;

public interface WorkLogService extends IService<WorkLog> {

    IPage<WorkLog> getWorkLogPage(Integer pageNum, Integer pageSize, Long userId);
}
