package com.enterprise.controller.admin;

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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "工资管理", description = "工资记录查询、新增、更新与删除")
@PreAuthorize("hasAuthority('salary:manage')")
@RestController
@RequestMapping("/api/salary")
public class SalaryAdminController {

    @Autowired
    private SalaryService salaryService;

    /**
     * 新增工资记录
     */
    @Operation(summary = "新增工资记录", description = "管理员专属；录入员工当月工资明细")
    @PostMapping("/add")
    public Result<?> addSalary(@RequestBody Salary salary) {
        salaryService.save(salary);
        log.info("新增工资记录 salaryId={} userId={} month={}",
                salary.getId(), salary.getUserId(), salary.getMonth());
        return Result.success("添加成功", null);
    }

    /**
     * 更新工资记录
     */
    @Operation(summary = "更新工资记录", description = "管理员专属；按 id 更新工资明细")
    @PutMapping("/update")
    public Result<?> updateSalary(@RequestBody Salary salary) {
        salaryService.updateById(salary);
        log.info("更新工资记录 salaryId={} userId={} month={}",
                salary.getId(), salary.getUserId(), salary.getMonth());
        return Result.success("更新成功", null);
    }

    /**
     * 删除工资记录
     */
    @Operation(summary = "删除工资记录", description = "管理员专属")
    @DeleteMapping("/delete/{id}")
    public Result<?> deleteSalary(@Parameter(description = "工资记录 ID", example = "1") @PathVariable Long id) {
        salaryService.removeById(id);
        log.info("删除工资记录 salaryId={}", id);
        return Result.success("删除成功", null);
    }
}
