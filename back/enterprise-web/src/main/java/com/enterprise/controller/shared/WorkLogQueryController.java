package com.enterprise.controller.shared;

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
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "工作日志", description = "工作日志查询、提交与维护")
@RestController
@RequestMapping("/api/worklog")
public class WorkLogQueryController {

    @Autowired
    private WorkLogService workLogService;

    /**
     * 分页查询工作日志
     */
    @Operation(summary = "分页查询工作日志", description = "管理员可查看全员；员工只能查看本人")
    @GetMapping("/list")
    public Result<?> getWorkLogList(
            @Parameter(description = "页码", example = "1") @RequestParam(defaultValue = "1") Integer pageNum,
            @Parameter(description = "每页条数", example = "10") @RequestParam(defaultValue = "10") Integer pageSize,
            @Parameter(description = "员工 ID，管理员可用") @RequestParam(required = false) Long userId) {
        if (!"admin".equals(UserContext.getRole())) {
            userId = UserContext.getUserId();
        }
        IPage<WorkLog> result = workLogService.getWorkLogPage(pageNum, pageSize, userId);
        log.debug("分页查询工作日志 pageNum={} pageSize={} userId={} total={}",
                pageNum, pageSize, userId, result.getTotal());
        return Result.success(result);
    }

    /**
     * 删除工作日志
     */
    @Operation(summary = "删除工作日志", description = "管理员可删任意日志；员工只能删本人的日志")
    @DeleteMapping("/delete/{id}")
    public Result<?> deleteWorkLog(@Parameter(description = "工作日志 ID", example = "1") @PathVariable Long id) {
        WorkLog existing = workLogService.getById(id);
        if (existing == null) {
            log.warn("删除工作日志失败：日志不存在 workLogId={}", id);
            return Result.error("工作日志不存在");
        }
        if (!"admin".equals(UserContext.getRole())
                && !UserContext.getUserId().equals(existing.getUserId())) {
            log.warn("删除工作日志被拒绝：越权操作 workLogId={} operatorId={} ownerId={}",
                    id, UserContext.getUserId(), existing.getUserId());
            return Result.error("无权删除他人的工作日志");
        }
        workLogService.removeById(id);
        log.info("删除工作日志 workLogId={} userId={}", id, existing.getUserId());
        return Result.success("删除成功", null);
    }
}
