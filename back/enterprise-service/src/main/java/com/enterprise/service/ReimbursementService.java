package com.enterprise.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.enterprise.entity.Reimbursement;

public interface ReimbursementService extends IService<Reimbursement> {

    IPage<Reimbursement> getReimbursementPage(Integer pageNum, Integer pageSize, Long userId, String status);
}
