package com.enterprise.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.enterprise.entity.Attendance;

public interface AttendanceService extends IService<Attendance> {

    IPage<Attendance> getAttendancePage(Integer pageNum, Integer pageSize, Long userId, String month);
}
