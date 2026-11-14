package com.enterprise.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.enterprise.entity.LeaveRequest;

public interface LeaveRequestService extends IService<LeaveRequest> {

    IPage<LeaveRequest> getLeavePage(Integer pageNum, Integer pageSize, Long userId, String status);
}
