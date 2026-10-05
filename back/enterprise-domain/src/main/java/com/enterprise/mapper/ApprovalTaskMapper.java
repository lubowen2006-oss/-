package com.enterprise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.entity.ApprovalTask;
import com.enterprise.entity.ApprovalTaskRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ApprovalTaskMapper extends BaseMapper<ApprovalTask> {

    @Select("SELECT * FROM approval_task WHERE instance_id = #{instanceId} ORDER BY node_no")
    List<ApprovalTask> selectByInstance(@Param("instanceId") Long instanceId);

    @Select("SELECT * FROM approval_task WHERE instance_id = #{instanceId} AND node_no = #{nodeNo} LIMIT 1")
    ApprovalTask selectByInstanceNode(@Param("instanceId") Long instanceId, @Param("nodeNo") Integer nodeNo);

    @Select("SELECT COUNT(*) FROM approval_task WHERE instance_id = #{instanceId} AND status = 'APPROVED'")
    long countApproved(@Param("instanceId") Long instanceId);

    /**
     * 我的待办/已办：联表带出业务摘要字段，避免 Service 端 N+1。
     */
    @Select("<script>"
            + "SELECT t.id AS taskId, t.instance_id AS instanceId, t.node_no AS nodeNo, "
            + "t.node_name AS nodeName, t.status AS taskStatus, t.due_at AS dueAt, t.create_time AS createTime, t.acted_at AS actedAt, "
            + "i.biz_type AS bizType, i.biz_id AS bizId, i.status AS instanceStatus, "
            + "i.applicant_id AS applicantId, u.real_name AS applicantName, "
            + "l.leave_type AS leaveType, l.start_date AS leaveStartDate, l.end_date AS leaveEndDate, l.days AS leaveDays, "
            + "r.type AS reimbType, r.amount AS reimbAmount "
            + "FROM approval_task t "
            + "JOIN approval_instance i ON i.id = t.instance_id "
            + "LEFT JOIN sys_user u ON u.id = i.applicant_id AND u.deleted = 0 "
            + "LEFT JOIN leave_request l ON i.biz_type = 'LEAVE' AND l.id = i.biz_id AND l.deleted = 0 "
            + "LEFT JOIN reimbursement r ON i.biz_type = 'REIMBURSEMENT' AND r.id = i.biz_id AND r.deleted = 0 "
            + "WHERE t.assignee_id = #{userId} AND t.status IN "
            + "<foreach collection='statuses' item='s' open='(' separator=',' close=')'>#{s}</foreach> "
            + "<if test='pendingOnly'> AND i.status = 'RUNNING' AND i.current_node = t.node_no </if>"
            + "ORDER BY t.create_time DESC, t.id DESC"
            + "</script>")
    IPage<ApprovalTaskRow> selectMyTasks(IPage<ApprovalTaskRow> page,
                                         @Param("userId") Long userId,
                                         @Param("statuses") List<String> statuses,
                                         @Param("pendingOnly") boolean pendingOnly);

    /**
     * 条件更新：只有 PENDING + 指定审批人才能落审批结果。
     */
    @Update("UPDATE approval_task SET status = #{status}, `comment` = #{comment}, "
            + "acted_at = #{actedAt}, update_time = NOW() "
            + "WHERE id = #{taskId} AND status = 'PENDING' AND assignee_id = #{assigneeId}")
    int markActed(@Param("taskId") Long taskId,
                  @Param("assigneeId") Long assigneeId,
                  @Param("status") String status,
                  @Param("comment") String comment,
                  @Param("actedAt") LocalDateTime actedAt);

    /**
     * 激活下一节点（设置 24h SLA）。
     */
    @Update("UPDATE approval_task SET due_at = #{dueAt}, update_time = NOW() "
            + "WHERE instance_id = #{instanceId} AND node_no = #{nodeNo} AND status = 'PENDING'")
    int activateNode(@Param("instanceId") Long instanceId,
                     @Param("nodeNo") Integer nodeNo,
                     @Param("dueAt") LocalDateTime dueAt);

    /**
     * 流程终止：剩余 PENDING 任务全部 SKIPPED。
     */
    @Update("UPDATE approval_task SET status = 'SKIPPED', `comment` = #{comment}, update_time = NOW() "
            + "WHERE instance_id = #{instanceId} AND status = 'PENDING'")
    int skipPending(@Param("instanceId") Long instanceId, @Param("comment") String comment);

    /**
     * 转交：保留 due_at，仅改审批人。
     */
    @Update("UPDATE approval_task SET assignee_id = #{toUserId}, assignee_name = #{toName}, update_time = NOW() "
            + "WHERE id = #{taskId} AND status = 'PENDING' AND assignee_id = #{fromUserId}")
    int reassign(@Param("taskId") Long taskId,
                 @Param("fromUserId") Long fromUserId,
                 @Param("toUserId") Long toUserId,
                 @Param("toName") String toName);

    @Select("SELECT COUNT(*) FROM approval_task t JOIN approval_instance i ON i.id = t.instance_id "
            + "WHERE t.assignee_id = #{userId} AND t.status = 'PENDING' "
            + "AND i.status = 'RUNNING' AND i.current_node = t.node_no")
    long countPending(@Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM approval_task t JOIN approval_instance i ON i.id = t.instance_id "
            + "WHERE t.assignee_id = #{userId} AND t.status = 'PENDING' "
            + "AND i.status = 'RUNNING' AND i.current_node = t.node_no "
            + "AND t.due_at IS NOT NULL AND t.due_at < #{now}")
    long countOverdue(@Param("userId") Long userId, @Param("now") LocalDateTime now);

    @Select("SELECT COUNT(*) FROM approval_task WHERE assignee_id = #{userId} "
            + "AND status IN ('APPROVED', 'REJECTED') AND acted_at >= #{since}")
    long countDoneSince(@Param("userId") Long userId, @Param("since") LocalDateTime since);
}
