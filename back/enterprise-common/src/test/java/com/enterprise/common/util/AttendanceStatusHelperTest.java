package com.enterprise.common.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WO-09：考勤状态判定规则的纯单元测试。
 */
class AttendanceStatusHelperTest {

    private static LocalDateTime at(int hour, int minute) {
        return LocalDateTime.of(2026, 12, 10, hour, minute);
    }

    @Test
    @DisplayName("9:00 上班、18:00 下班判定 normal")
    void shouldReturnNormal_whenOnTime() {
        assertThat(AttendanceStatusHelper.resolve(at(9, 0), at(18, 0))).isEqualTo("normal");
    }

    @Test
    @DisplayName("晚于 9:00 上班判定 late")
    void shouldReturnLate_whenClockInAfterNine() {
        assertThat(AttendanceStatusHelper.resolve(at(9, 1), at(18, 30))).isEqualTo("late");
    }

    @Test
    @DisplayName("早于 18:00 下班判定 early")
    void shouldReturnEarly_whenClockOutBeforeEighteen() {
        assertThat(AttendanceStatusHelper.resolve(at(8, 50), at(17, 59))).isEqualTo("early");
    }

    @Test
    @DisplayName("无上班卡判定 absent")
    void shouldReturnAbsent_whenClockInIsNull() {
        assertThat(AttendanceStatusHelper.resolve(null, at(18, 0))).isEqualTo("absent");
    }

    @Test
    @DisplayName("未迟到但下班早于上班（时长非法）判定 early")
    void shouldReturnEarly_whenClockOutBeforeClockIn() {
        assertThat(AttendanceStatusHelper.resolve(at(8, 30), at(8, 0))).isEqualTo("early");
    }

    @Test
    @DisplayName("上班即迟到时优先级高于时长非法，判定 late")
    void shouldReturnLate_whenLateAndClockOutBeforeClockIn() {
        assertThat(AttendanceStatusHelper.resolve(at(10, 0), at(9, 30))).isEqualTo("late");
    }

    @Test
    @DisplayName("只有上班卡且未迟到判定 normal")
    void shouldReturnNormal_whenOnlyClockInAndNotLate() {
        assertThat(AttendanceStatusHelper.resolve(at(8, 30), null)).isEqualTo("normal");
    }

    @Test
    @DisplayName("只有上班卡且迟到判定 late")
    void shouldReturnLate_whenOnlyClockInAndLate() {
        assertThat(AttendanceStatusHelper.resolve(at(9, 30), null)).isEqualTo("late");
    }

    @Test
    @DisplayName("迟到同时早退时 late 优先")
    void shouldReturnLate_whenBothLateAndEarly() {
        assertThat(AttendanceStatusHelper.resolve(at(9, 10), at(16, 0))).isEqualTo("late");
    }
}
