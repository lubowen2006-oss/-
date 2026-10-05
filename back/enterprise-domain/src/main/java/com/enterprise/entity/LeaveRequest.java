package com.enterprise.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("leave_request")
public class LeaveRequest {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String employeeName;

    private String leaveType;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startDate;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endDate;

    private Integer days;

    private String reason;

    /**
     * 审批状态: pending-待审批, approved-已批准, rejected-已拒绝, cancelled-已撤销
     */
    private String status;

    private Long approverId;

    /** 审批人姓名：非表字段，由 Service 按 approverId 回填，供列表展示。 */
    @TableField(exist = false)
    private String approverName;

    private String approverComment;

    /** WO-10A：当前审批节点，0=无流程（历史数据）。 */
    private Integer approvalNode;

    /** WO-10A：审批节点总数，0=无流程（历史数据）。 */
    private Integer approvalTotal;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;
}
