package com.enterprise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.entity.LeaveRequest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface LeaveRequestMapper extends BaseMapper<LeaveRequest> {

    /**
     * WO-10A：与本人已存在的 pending/approved 请假做日期重叠计数。
     */
    @Select("SELECT COUNT(*) FROM leave_request WHERE user_id = #{userId} AND deleted = 0 " +
            "AND status IN ('pending', 'approved') " +
            "AND start_date <= #{end} AND end_date >= #{start}")
    long countOverlap(@Param("userId") Long userId,
                      @Param("start") LocalDateTime start,
                      @Param("end") LocalDateTime end);
}
