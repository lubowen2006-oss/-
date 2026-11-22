package com.enterprise.controller.shared;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.entity.Salary;
import com.enterprise.service.SalaryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "工资管理", description = "工资记录查询、新增、更新与删除")
@RestController
@RequestMapping("/api/salary")
public class SalaryQueryController {

    @Autowired
    private SalaryService salaryService;

    /**
     * 分页查询工资记录
     */
    @Operation(summary = "分页查询工资记录", description = "管理员可查看全员；员工只能查看本人。可按月份筛选")
    @GetMapping("/list")
    public Result<?> getSalaryList(
            @Parameter(description = "页码", example = "1") @RequestParam(defaultValue = "1") Integer pageNum,
            @Parameter(description = "每页条数", example = "10") @RequestParam(defaultValue = "10") Integer pageSize,
            @Parameter(description = "员工 ID，管理员可用") @RequestParam(required = false) Long userId,
            @Parameter(description = "月份，格式 yyyy-MM") @RequestParam(required = false) String month) {
        if (!"admin".equals(UserContext.getRole())) {
            userId = UserContext.getUserId();
        }
        IPage<Salary> result = salaryService.getSalaryPage(pageNum, pageSize, userId, month);
        log.debug("分页查询工资记录 pageNum={} pageSize={} userId={} month={} total={}",
                pageNum, pageSize, userId, month, result.getTotal());
        return Result.success(result);
    }
}
