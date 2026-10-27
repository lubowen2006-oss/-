package com.enterprise.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.enterprise.entity.Task;

public interface TaskService extends IService<Task> {

    IPage<Task> getTaskPage(Integer pageNum, Integer pageSize, Long assigneeId, String status);
}
