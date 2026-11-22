package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.enterprise.entity.Attendance;
import com.enterprise.mapper.AttendanceMapper;
import com.enterprise.service.AttendanceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class AttendanceServiceImpl extends ServiceImpl<AttendanceMapper, Attendance> implements AttendanceService {

    @Override
    public IPage<Attendance> getAttendancePage(Integer pageNum, Integer pageSize, Long userId, String month) {
        LambdaQueryWrapper<Attendance> wrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            wrapper.eq(Attendance::getUserId, userId);
        }
        if (month != null && !month.isEmpty()) {
            wrapper.apply("DATE_FORMAT(attendance_date, '%Y-%m') = {0}", month);
        }
        wrapper.orderByDesc(Attendance::getAttendanceDate);
        Page<Attendance> page = new Page<>(pageNum, pageSize);
        IPage<Attendance> result = page(page, wrapper);
        log.debug("查询考勤分页 pageNum={} pageSize={} userId={} month={} total={}",
                pageNum, pageSize, userId, month, result.getTotal());
        return result;
    }
}
