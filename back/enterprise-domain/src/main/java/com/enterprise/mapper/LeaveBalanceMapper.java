package com.enterprise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.entity.LeaveBalance;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface LeaveBalanceMapper extends BaseMapper<LeaveBalance> {

    /**
     * 按唯一键查询额度台账。
     */
    @Select("SELECT * FROM leave_balance WHERE user_id = #{userId} AND `year` = #{year} "
            + "AND leave_type = #{leaveType} LIMIT 1")
    LeaveBalance selectOneByKey(@Param("userId") Long userId,
                                @Param("year") Integer year,
                                @Param("leaveType") String leaveType);

    @Select("SELECT * FROM leave_balance WHERE user_id = #{userId} AND `year` = #{year} "
            + "ORDER BY id")
    List<LeaveBalance> selectByUserYear(@Param("userId") Long userId, @Param("year") Integer year);

    /**
     * 条件扣减：只有“已用 + 本次 &lt;= 总额”才成功，返回影响行数（0 表示余额不足）。
     */
    @Update("UPDATE leave_balance SET used_days = used_days + #{days}, version = version + 1, "
            + "update_time = NOW() WHERE user_id = #{userId} AND `year` = #{year} "
            + "AND leave_type = #{leaveType} AND used_days + #{days} <= total_days")
    int deduct(@Param("userId") Long userId,
               @Param("year") Integer year,
               @Param("leaveType") String leaveType,
               @Param("days") Integer days);
}
