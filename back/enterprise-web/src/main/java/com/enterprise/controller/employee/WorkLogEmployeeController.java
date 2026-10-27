package com.enterprise.controller.employee;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.entity.WorkLog;
import com.enterprise.service.WorkLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "工作日志", description = "工作日志查询、提交与维护")
@PreAuthorize("hasAuthority('worklog:write')")
@RestController
@RequestMapping("/api/worklog")
public class WorkLogEmployeeController {

    @Autowired
    private WorkLogService workLogService;

    /**
     * 新增工作日志
     */
    @Operation(summary = "新增工作日志", description = "员工提交时自动绑定本人；管理员需指定员工")
    @PostMapping("/add")
    public Result<?> addWorkLog(@RequestBody WorkLog workLog) {
        if (!"admin".equals(UserContext.getRole())) {
            workLog.setUserId(UserContext.getUserId());
        } else if (workLog.getUserId() == null) {
            log.warn("提交工作日志失败：管理员未指定员工");
            return Result.error("请指定员工");
        }
        workLog.setStatus("submitted");
        workLogService.save(workLog);
        log.info("提交工作日志 workLogId={} userId={} status={}",
                workLog.getId(), workLog.getUserId(), workLog.getStatus());
        return Result.success("提交成功", null);
    }

    /**
     * 更新工作日志
     */
    @Operation(summary = "更新工作日志", description = "管理员可改任意日志；员工只能改本人的日志")
    @PutMapping("/update")
    public Result<?> updateWorkLog(@RequestBody WorkLog workLog) {
        WorkLog existing = workLogService.getById(workLog.getId());
        if (existing == null) {
            log.warn("更新工作日志失败：日志不存在 workLogId={}", workLog.getId());
            return Result.error("工作日志不存在");
        }
        if (!"admin".equals(UserContext.getRole())
                && !UserContext.getUserId().equals(existing.getUserId())) {
            log.warn("更新工作日志被拒绝：越权操作 workLogId={} operatorId={} ownerId={}",
                    workLog.getId(), UserContext.getUserId(), existing.getUserId());
            return Result.error("无权修改他人的工作日志");
        }
        workLog.setUserId(existing.getUserId());
        workLogService.updateById(workLog);
        log.info("更新工作日志 workLogId={} userId={}", workLog.getId(), existing.getUserId());
        return Result.success("更新成功", null);
    }
}
