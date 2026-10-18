package com.enterprise.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("reimbursement")
public class Reimbursement {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String employeeName;

    private String type;

    private BigDecimal amount;

    private String reason;

    /** 凭证图片 URL 列表，JSON 数组字符串 */
    private String attachments;

    /**
     * 审批状态: pending-待审批, approved-已批准, rejected-已拒绝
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
