package com.enterprise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.entity.ApprovalInstance;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ApprovalInstanceMapper extends BaseMapper<ApprovalInstance> {

    @Select("SELECT * FROM approval_instance WHERE biz_type = #{bizType} AND biz_id = #{bizId} LIMIT 1")
    ApprovalInstance selectByBiz(@Param("bizType") String bizType, @Param("bizId") Long bizId);

    @Select("SELECT * FROM approval_instance WHERE applicant_id = #{applicantId} ORDER BY id DESC")
    List<ApprovalInstance> selectByApplicant(@Param("applicantId") Long applicantId);

    /**
     * 实例推进：仅当仍为 RUNNING 且当前节点与本次审批节点一致时成功。
     */
    @Update("UPDATE approval_instance SET current_node = #{nextNode}, update_time = NOW() "
            + "WHERE id = #{id} AND status = 'RUNNING' AND current_node = #{currentNode}")
    int advance(@Param("id") Long id,
                @Param("currentNode") Integer currentNode,
                @Param("nextNode") Integer nextNode);

    /**
     * 实例终态：仅当仍为 RUNNING 且当前节点一致时成功。
     */
    @Update("UPDATE approval_instance SET status = #{status}, update_time = NOW() "
            + "WHERE id = #{id} AND status = 'RUNNING' AND current_node = #{currentNode}")
    int finish(@Param("id") Long id,
               @Param("currentNode") Integer currentNode,
               @Param("status") String status);

    /**
     * 撤销：仅首节点、仍 RUNNING 时成功。
     */
    @Update("UPDATE approval_instance SET status = 'CANCELLED', update_time = NOW() "
            + "WHERE id = #{id} AND status = 'RUNNING' AND current_node = 1")
    int cancel(@Param("id") Long id);
}
