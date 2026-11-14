package com.enterprise.service.impl;

import com.enterprise.common.exception.BusinessException;
import com.enterprise.entity.LeaveBalance;
import com.enterprise.mapper.LeaveBalanceMapper;
import com.enterprise.service.dto.LeaveBalanceView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WO-10A：假期额度服务测试（懒创建、余额计算、校验、条件扣减）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LeaveBalanceServiceImplTest {

    @Mock
    private LeaveBalanceMapper leaveBalanceMapper;

    private LeaveBalanceServiceImpl leaveBalanceService;

    @BeforeEach
    void setUp() {
        leaveBalanceService = new LeaveBalanceServiceImpl(leaveBalanceMapper);
    }

    private LeaveBalance balance(String type, int total, int used) {
        LeaveBalance balance = new LeaveBalance();
        balance.setId(1L);
        balance.setUserId(3L);
        balance.setYear(2026);
        balance.setLeaveType(type);
        balance.setTotalDays(total);
        balance.setUsedDays(used);
        return balance;
    }

    @Test
    @DisplayName("额度缺失时懒创建 3 类默认值：年假 5 / 病假 10 / 事假 5")
    void shouldLazyCreateDefaults_whenBalancesMissing() {
        when(leaveBalanceMapper.selectOneByKey(anyLong(), anyInt(), anyString())).thenReturn(null);

        List<LeaveBalanceView> views = leaveBalanceService.getBalances(3L, 2026);

        assertThat(views).hasSize(3);
        assertThat(views).extracting(LeaveBalanceView::getLeaveType)
                .containsExactly("年假", "病假", "事假");
        assertThat(views).extracting(LeaveBalanceView::getTotalDays).containsExactly(5, 10, 5);
        assertThat(views).extracting(LeaveBalanceView::getUsedDays).containsExactly(0, 0, 0);
        assertThat(views).extracting(LeaveBalanceView::getRemainingDays).containsExactly(5, 10, 5);
        verify(leaveBalanceMapper, times(3)).insert(any(LeaveBalance.class));
    }

    @Test
    @DisplayName("已有额度：返回剩余天数 = 总额 - 已用")
    void shouldCalculateRemainingDays_whenBalanceExists() {
        when(leaveBalanceMapper.selectOneByKey(3L, 2026, "年假")).thenReturn(balance("年假", 5, 2));
        when(leaveBalanceMapper.selectOneByKey(3L, 2026, "病假")).thenReturn(balance("病假", 10, 0));
        when(leaveBalanceMapper.selectOneByKey(3L, 2026, "事假")).thenReturn(balance("事假", 5, 1));

        List<LeaveBalanceView> views = leaveBalanceService.getBalances(3L, 2026);

        assertThat(views.get(0).getRemainingDays()).isEqualTo(3);
        assertThat(views.get(1).getRemainingDays()).isEqualTo(10);
        assertThat(views.get(2).getRemainingDays()).isEqualTo(4);
        verify(leaveBalanceMapper, never()).insert(any(LeaveBalance.class));
    }

    @Test
    @DisplayName("checkAvailable 余额足够时通过")
    void shouldPass_whenBalanceEnough() {
        when(leaveBalanceMapper.selectOneByKey(3L, 2026, "年假")).thenReturn(balance("年假", 5, 2));

        leaveBalanceService.checkAvailable(3L, 2026, "年假", 3);

        verify(leaveBalanceMapper, never()).insert(any(LeaveBalance.class));
    }

    @Test
    @DisplayName("checkAvailable 余额不足时提示剩余天数")
    void shouldThrow_whenBalanceNotEnough() {
        when(leaveBalanceMapper.selectOneByKey(3L, 2026, "年假")).thenReturn(balance("年假", 5, 4));

        assertThatThrownBy(() -> leaveBalanceService.checkAvailable(3L, 2026, "年假", 2))
                .isInstanceOf(BusinessException.class)
                .hasMessage("年假余额不足，剩余 1 天");
    }

    @Test
    @DisplayName("非法请假类型抛业务异常")
    void shouldThrow_whenLeaveTypeInvalid() {
        assertThatThrownBy(() -> leaveBalanceService.checkAvailable(3L, 2026, "婚假", 1))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("请假类型");
    }

    @Test
    @DisplayName("deduct 扣减成功")
    void shouldDeduct_whenRowsUpdated() {
        when(leaveBalanceMapper.selectOneByKey(3L, 2026, "年假")).thenReturn(balance("年假", 5, 0));
        when(leaveBalanceMapper.deduct(3L, 2026, "年假", 2)).thenReturn(1);

        leaveBalanceService.deduct(3L, 2026, "年假", 2);

        verify(leaveBalanceMapper).deduct(3L, 2026, "年假", 2);
    }

    @Test
    @DisplayName("deduct 条件更新 0 行：抛余额不足异常回滚")
    void shouldThrow_whenDeductAffectsNoRow() {
        when(leaveBalanceMapper.selectOneByKey(3L, 2026, "年假")).thenReturn(balance("年假", 5, 4));
        when(leaveBalanceMapper.deduct(3L, 2026, "年假", 2)).thenReturn(0);

        assertThatThrownBy(() -> leaveBalanceService.deduct(3L, 2026, "年假", 2))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("余额不足");
    }

    @Test
    @DisplayName("未登录用户查额度：403")
    void shouldThrow403_whenUserIdNull() {
        assertThatThrownBy(() -> leaveBalanceService.getBalances(null, 2026))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getCode()).isEqualTo(403));
    }

    @Test
    @DisplayName("重复初始化（唯一键冲突）时回查已有台账")
    void shouldReturnExisting_whenInsertDuplicated() {
        when(leaveBalanceMapper.selectOneByKey(3L, 2026, "年假"))
                .thenReturn(null)
                .thenReturn(balance("年假", 5, 0));
        when(leaveBalanceMapper.insert(any(LeaveBalance.class)))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("dup"));

        LeaveBalance result = leaveBalanceService.getOrCreate(3L, 2026, "年假");

        assertThat(result.getTotalDays()).isEqualTo(5);
        verify(leaveBalanceMapper, times(2)).selectOneByKey(eq(3L), eq(2026), eq("年假"));
    }
}
