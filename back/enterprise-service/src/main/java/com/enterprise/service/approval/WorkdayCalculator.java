package com.enterprise.service.approval;

import com.enterprise.common.exception.BusinessException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * WO-10A：工作日计算（纯函数，排除周六/周日，包含首尾）。
 */
public final class WorkdayCalculator {

    private WorkdayCalculator() {
    }

    /**
     * 计算 [start, end] 区间内的工作日天数。
     *
     * @throws BusinessException 日期为空或结束早于开始
     */
    public static int countWorkdays(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null) {
            throw new BusinessException("请假开始日期和结束日期不能为空");
        }
        LocalDate startDate = start.toLocalDate();
        LocalDate endDate = end.toLocalDate();
        if (endDate.isBefore(startDate)) {
            throw new BusinessException("结束日期不能早于开始日期");
        }
        int count = 0;
        for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
            DayOfWeek day = date.getDayOfWeek();
            if (day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY) {
                count++;
            }
        }
        return count;
    }

    public static boolean isWeekend(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }
}
