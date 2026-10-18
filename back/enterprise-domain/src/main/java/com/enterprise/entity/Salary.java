package com.enterprise.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("salary")
public class Salary {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String month;

    private BigDecimal baseSalary;

    private BigDecimal overtimePay;

    private BigDecimal bonus;

    private BigDecimal socialInsurance;

    private BigDecimal housingFund;

    private BigDecimal tax;

    private BigDecimal netSalary;

    private String status;

    private LocalDate payDate;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;
}
