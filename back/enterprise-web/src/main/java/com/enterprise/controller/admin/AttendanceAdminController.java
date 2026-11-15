package com.enterprise.controller.admin;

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
@PreAuthorize("hasAuthority('attendance:manage')")
@RestController
@RequestMapping("/api/attendance")
public class AttendanceAdminController {

    @Autowired
    private AttendanceService attendanceService;

    /**
     * 删除考勤记录
     */
    @Operation(summary = "删除考勤记录", description = "管理员专属")
    @DeleteMapping("/delete/{id}")
    public Result<?> deleteAttendance(@Parameter(description = "考勤记录 ID", example = "1") @PathVariable Long id) {
        attendanceService.removeById(id);
        log.info("删除考勤记录 recordId={}", id);
        return Result.success("删除成功", null);
    }
}
