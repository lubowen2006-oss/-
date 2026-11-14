package com.enterprise.service;

import com.enterprise.service.dto.LeaveBalanceView;

import java.util.List;

/**
 * WO-10A：假期额度服务。
 */
public interface LeaveBalanceService {

    /**
     * 本人年度额度（3 类），缺失时懒创建默认值。结果走 Redis 缓存 30 分钟。
     */
    List<LeaveBalanceView> getBalances(Long userId, int year);

    /**
     * 提交前校验额度，不足抛 {@code BusinessException(400)}。
     */
    void checkAvailable(Long userId, int year, String leaveType, int days);

    /**
     * 最终审批通过后条件扣减；扣减 0 行抛业务异常回滚审批事务。
     */
    void deduct(Long userId, int year, String leaveType, int days);
}
