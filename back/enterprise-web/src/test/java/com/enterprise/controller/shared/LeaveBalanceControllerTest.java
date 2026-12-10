package com.enterprise.controller.shared;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.common.exception.BusinessException;
import com.enterprise.service.LeaveBalanceService;
import com.enterprise.service.dto.LeaveBalanceView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WO-10A：假期额度 Controller 纯单元测试。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LeaveBalanceControllerTest {

    @Mock
    private LeaveBalanceService leaveBalanceService;

    @InjectMocks
    private LeaveBalanceController leaveBalanceController;

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("未指定年份：默认当前年")
    void shouldUseCurrentYear_whenYearMissing() {
        UserContext.setUserId(3L);
        int currentYear = LocalDate.now().getYear();
        when(leaveBalanceService.getBalances(3L, currentYear))
                .thenReturn(List.of(new LeaveBalanceView("年假", currentYear, 5, 1, 4)));

        Result<?> result = leaveBalanceController.balance(null);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).asList().hasSize(1);
        verify(leaveBalanceService).getBalances(3L, currentYear);
    }

    @Test
    @DisplayName("指定年份：按 year 查询")
    void shouldUseGivenYear() {
        UserContext.setUserId(3L);
        when(leaveBalanceService.getBalances(3L, 2026))
                .thenReturn(List.of(new LeaveBalanceView("事假", 2026, 5, 0, 5)));

        Result<?> result = leaveBalanceController.balance(2026);

        assertThat(result.getData()).asList().hasSize(1);
        verify(leaveBalanceService).getBalances(3L, 2026);
    }

    @Test
    @DisplayName("F2：未登录上下文由 Controller 直接抛 403，不进入缓存 SpEL")
    void shouldThrowForbidden_whenNoUserContext() {
        UserContext.clear();

        assertThatThrownBy(() -> leaveBalanceController.balance(2026))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(403));
        verify(leaveBalanceService, never()).getBalances(any(), anyInt());
    }
}
