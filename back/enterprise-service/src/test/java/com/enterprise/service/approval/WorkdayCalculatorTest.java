package com.enterprise.service.approval;

import com.enterprise.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WO-10A：工作日计算纯函数测试。
 */
class WorkdayCalculatorTest {

    private static LocalDateTime at(int year, int month, int day) {
        return LocalDateTime.of(year, month, day, 9, 0);
    }

    @Test
    @DisplayName("同一天（工作日）算 1 天")
    void shouldCountOneDay_whenSameWorkday() {
        assertThat(WorkdayCalculator.countWorkdays(at(2026, 12, 28), at(2026, 12, 28)))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("跨周末只算工作日：周五到周一 2 天")
    void shouldExcludeWeekend_whenCrossWeekend() {
        assertThat(WorkdayCalculator.countWorkdays(at(2026, 12, 25), at(2026, 12, 28)))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("整周 5 个工作日")
    void shouldCountFiveDays_whenFullWorkWeek() {
        assertThat(WorkdayCalculator.countWorkdays(at(2026, 12, 14), at(2026, 12, 18)))
                .isEqualTo(5);
    }

    @Test
    @DisplayName("纯周末返回 0")
    void shouldReturnZero_whenOnlyWeekend() {
        assertThat(WorkdayCalculator.countWorkdays(at(2026, 12, 26), at(2026, 12, 27)))
                .isZero();
    }

    @Test
    @DisplayName("起止倒置抛业务异常")
    void shouldThrow_whenEndBeforeStart() {
        assertThatThrownBy(() -> WorkdayCalculator.countWorkdays(at(2026, 12, 18), at(2026, 12, 17)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("结束日期不能早于开始日期");
    }

    @Test
    @DisplayName("日期为 null 抛业务异常")
    void shouldThrow_whenDateNull() {
        assertThatThrownBy(() -> WorkdayCalculator.countWorkdays(null, at(2026, 12, 17)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不能为空");
        assertThatThrownBy(() -> WorkdayCalculator.countWorkdays(at(2026, 12, 17), null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不能为空");
    }

    @Test
    @DisplayName("周末判断")
    void shouldDetectWeekend() {
        assertThat(WorkdayCalculator.isWeekend(LocalDate.of(2026, 12, 26))).isTrue();
        assertThat(WorkdayCalculator.isWeekend(LocalDate.of(2026, 12, 28))).isFalse();
    }
}
