package com.enterprise.service.impl;

import com.enterprise.common.exception.BusinessException;
import com.enterprise.entity.LeaveBalance;
import com.enterprise.mapper.LeaveBalanceMapper;
import com.enterprise.service.LeaveBalanceService;
import com.enterprise.service.dto.LeaveBalanceView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * WO-10A：假期额度实现。
 *
 * <p>默认额度：年假 5、病假 10、事假 5；按 (user_id, year, leave_type) 懒创建。
 * 扣减使用条件 SQL，余额不足时影响行数为 0，由调用方回滚整个审批事务。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LeaveBalanceServiceImpl implements LeaveBalanceService {

    /** 固定展示顺序与默认额度。 */
    static final Map<String, Integer> DEFAULT_TOTALS = new LinkedHashMap<>();

    static {
        DEFAULT_TOTALS.put("年假", 5);
        DEFAULT_TOTALS.put("病假", 10);
        DEFAULT_TOTALS.put("事假", 5);
    }

    private final LeaveBalanceMapper leaveBalanceMapper;

    @Override
    @Cacheable(cacheNames = "leaveBalance", key = "#userId.toString() + ':' + #year")
    public List<LeaveBalanceView> getBalances(Long userId, int year) {
        if (userId == null) {
            throw new BusinessException(403, "未登录或用户信息缺失");
        }
        log.debug("[cache-miss] leaveBalance userId={} year={}", userId, year);
        List<LeaveBalanceView> views = new ArrayList<>(DEFAULT_TOTALS.size());
        for (Map.Entry<String, Integer> entry : DEFAULT_TOTALS.entrySet()) {
            LeaveBalance balance = getOrCreate(userId, year, entry.getKey());
            int total = balance.getTotalDays() == null ? 0 : balance.getTotalDays();
            int used = balance.getUsedDays() == null ? 0 : balance.getUsedDays();
            views.add(new LeaveBalanceView(entry.getKey(), year, total, used, total - used));
        }
        return views;
    }

    @Override
    public void checkAvailable(Long userId, int year, String leaveType, int days) {
        validateType(leaveType);
        if (days <= 0) {
            throw new BusinessException("请假天数必须大于 0");
        }
        LeaveBalance balance = getOrCreate(userId, year, leaveType);
        int total = balance.getTotalDays() == null ? 0 : balance.getTotalDays();
        int used = balance.getUsedDays() == null ? 0 : balance.getUsedDays();
        int remaining = total - used;
        if (days > remaining) {
            throw new BusinessException(leaveType + "余额不足，剩余 " + Math.max(remaining, 0) + " 天");
        }
    }

    @Override
    @CacheEvict(cacheNames = "leaveBalance", key = "#userId.toString() + ':' + #year")
    public void deduct(Long userId, int year, String leaveType, int days) {
        validateType(leaveType);
        getOrCreate(userId, year, leaveType);
        int rows = leaveBalanceMapper.deduct(userId, year, leaveType, days);
        if (rows == 0) {
            LeaveBalance balance = leaveBalanceMapper.selectOneByKey(userId, year, leaveType);
            int total = balance == null || balance.getTotalDays() == null ? 0 : balance.getTotalDays();
            int used = balance == null || balance.getUsedDays() == null ? 0 : balance.getUsedDays();
            int remaining = Math.max(total - used, 0);
            log.warn("[leaveBalance] 额度扣减失败 userId={} year={} type={} days={}",
                    userId, year, leaveType, days);
            throw new BusinessException(leaveType + "余额不足，剩余 " + remaining + " 天");
        }
        log.info("[leaveBalance] 额度已扣减 userId={} year={} type={} days={}", userId, year, leaveType, days);
    }

    /**
     * 懒创建额度台账；并发初始化由唯一键兜底。
     */
    LeaveBalance getOrCreate(Long userId, int year, String leaveType) {
        LeaveBalance balance = leaveBalanceMapper.selectOneByKey(userId, year, leaveType);
        if (balance != null) {
            return balance;
        }
        LeaveBalance created = new LeaveBalance();
        created.setUserId(userId);
        created.setYear(year);
        created.setLeaveType(leaveType);
        created.setTotalDays(DEFAULT_TOTALS.getOrDefault(leaveType, 0));
        created.setUsedDays(0);
        created.setVersion(0);
        try {
            leaveBalanceMapper.insert(created);
            log.info("[leaveBalance] 懒创建额度 userId={} year={} type={} total={}",
                    userId, year, leaveType, created.getTotalDays());
            return created;
        } catch (DuplicateKeyException e) {
            LeaveBalance existing = leaveBalanceMapper.selectOneByKey(userId, year, leaveType);
            if (existing == null) {
                throw e;
            }
            return existing;
        }
    }

    private void validateType(String leaveType) {
        if (leaveType == null || !DEFAULT_TOTALS.containsKey(leaveType)) {
            throw new BusinessException("请假类型只能是年假、事假或病假");
        }
    }
}
