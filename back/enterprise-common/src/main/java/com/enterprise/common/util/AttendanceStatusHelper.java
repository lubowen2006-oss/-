package com.enterprise.common.util;

import java.time.LocalDateTime;
import java.time.LocalTime;

public final class AttendanceStatusHelper {

    private static final LocalTime WORK_START = LocalTime.of(9, 0);
    private static final LocalTime WORK_END = LocalTime.of(18, 0);

    private AttendanceStatusHelper() {
    }

    /**
     * 根据上下班打卡时间判定考勤状态
     */
    public static String resolve(LocalDateTime clockIn, LocalDateTime clockOut) {
        if (clockIn == null) {
            return "absent";
        }

        boolean late = clockIn.toLocalTime().isAfter(WORK_START);
        if (clockOut == null) {
            return late ? "late" : "normal";
        }

        boolean early = clockOut.toLocalTime().isBefore(WORK_END);
        boolean invalidDuration = !clockOut.isAfter(clockIn);

        if (late) {
            return "late";
        }
        if (early || invalidDuration) {
            return "early";
        }
        return "normal";
    }
}
