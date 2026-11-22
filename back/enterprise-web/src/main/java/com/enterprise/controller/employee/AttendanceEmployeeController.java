package com.enterprise.controller.employee;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.entity.Attendance;
import com.enterprise.service.AttendanceService;
import com.enterprise.common.util.AttendanceStatusHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "考勤管理", description = "考勤记录查询、签到签退与删除")
@PreAuthorize("hasAuthority('attendance:clock')")
@RestController
@RequestMapping("/api/attendance")
public class AttendanceEmployeeController {

    @Autowired
    private AttendanceService attendanceService;

    /**
     * 签到打卡
     */
    @Operation(summary = "签到打卡", description = "同一天重复签到会返回错误；考勤状态由签到时间自动判定")
    @PostMapping("/clock-in")
    public Result<?> clockIn(@RequestBody Attendance attendance) {
        // 员工打卡强制本人，忽略 body 中的 userId；管理员代打卡必须显式指定员工
        if (!"admin".equals(UserContext.getRole())) {
            attendance.setUserId(UserContext.getUserId());
        } else if (attendance.getUserId() == null) {
            log.warn("签到失败：管理员未指定员工");
            return Result.error("请指定员工");
        }
        if (attendance.getUserId() == null || attendance.getAttendanceDate() == null) {
            log.warn("签到失败：打卡信息不完整 userId={}", attendance.getUserId());
            return Result.error("打卡信息不完整");
        }
        LambdaQueryWrapper<Attendance> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Attendance::getUserId, attendance.getUserId())
                .eq(Attendance::getAttendanceDate, attendance.getAttendanceDate());
        if (attendanceService.count(wrapper) > 0) {
            log.warn("重复签到 userId={} attendanceDate={}", attendance.getUserId(), attendance.getAttendanceDate());
            return Result.error("今日已签到，请勿重复打卡");
        }
        attendance.setStatus(AttendanceStatusHelper.resolve(attendance.getClockInTime(), null));
        attendanceService.save(attendance);
        log.info("签到成功 recordId={} userId={} attendanceDate={}",
                attendance.getId(), attendance.getUserId(), attendance.getAttendanceDate());
        return Result.success("签到成功", null);
    }

    /**
     * 签退打卡
     */
    @Operation(summary = "签退打卡", description = "按考勤记录 id 补填签退时间；已签退的记录不允许重复签退")
    @PutMapping("/clock-out/{id}")
    public Result<?> clockOut(@Parameter(description = "考勤记录 ID", example = "1") @PathVariable Long id, @RequestBody Attendance attendance) {
        Attendance existing = attendanceService.getById(id);
        if (existing == null) {
            log.warn("签退失败：考勤记录不存在 recordId={}", id);
            return Result.error("考勤记录不存在");
        }
        if (!"admin".equals(UserContext.getRole())
                && !UserContext.getUserId().equals(existing.getUserId())) {
            log.warn("签退被拒绝：无权操作他人考勤记录 recordId={} operatorId={} ownerId={}",
                    id, UserContext.getUserId(), existing.getUserId());
            return Result.error("无权操作他人的考勤记录");
        }
        if (existing.getClockOutTime() != null) {
            log.warn("重复签退 recordId={} userId={}", id, existing.getUserId());
            return Result.error("今日已签退，请勿重复打卡");
        }
        existing.setClockOutTime(attendance.getClockOutTime());
        existing.setStatus(AttendanceStatusHelper.resolve(existing.getClockInTime(), existing.getClockOutTime()));
        attendanceService.updateById(existing);
        log.info("签退成功 recordId={} userId={}", id, existing.getUserId());
        return Result.success("签退成功", null);
    }
}
