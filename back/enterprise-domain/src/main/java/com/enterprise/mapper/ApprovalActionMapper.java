package com.enterprise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.entity.ApprovalAction;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ApprovalActionMapper extends BaseMapper<ApprovalAction> {

    @Select("SELECT * FROM approval_action WHERE instance_id = #{instanceId} ORDER BY create_time, id")
    List<ApprovalAction> selectByInstance(@Param("instanceId") Long instanceId);
}
