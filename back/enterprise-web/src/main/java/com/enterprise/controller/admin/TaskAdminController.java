package com.enterprise.controller.admin;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.entity.Task;
import com.enterprise.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "任务管理", description = "任务查询、创建、更新与删除")
@PreAuthorize("hasAuthority('task:manage')")
@RestController
@RequestMapping("/api/task")
public class TaskAdminController {

    @Autowired
    private TaskService taskService;

    /**
     * 分页查询任务列表
     */
    @Operation(summary = "分页查询任务列表", description = "支持按负责人与任务状态筛选")
    @GetMapping("/list")
    public Result<?> getTaskList(
            @Parameter(description = "页码", example = "1") @RequestParam(defaultValue = "1") Integer pageNum,
            @Parameter(description = "每页条数", example = "10") @RequestParam(defaultValue = "10") Integer pageSize,
            @Parameter(description = "负责人 ID") @RequestParam(required = false) Long assigneeId,
            @Parameter(description = "任务状态：in_progress / completed 等") @RequestParam(required = false) String status) {
        IPage<Task> result = taskService.getTaskPage(pageNum, pageSize, assigneeId, status);
        log.debug("分页查询任务 pageNum={} pageSize={} assigneeId={} status={} total={}",
                pageNum, pageSize, assigneeId, status, result.getTotal());
        return Result.success(result);
    }

    /**
     * 获取任务详情
     */
    @Operation(summary = "获取任务详情", description = "按 id 查询单个任务")
    @GetMapping("/{id}")
    public Result<?> getTaskById(@Parameter(description = "任务 ID", example = "1") @PathVariable Long id) {
        Task task = taskService.getById(id);
        log.debug("查询任务详情 taskId={} found={}", id, task != null);
        return Result.success(task);
    }

    /**
     * 新增任务
     */
    @Operation(summary = "新增任务", description = "管理员专属；未传进度默认 0，未传状态默认 in_progress")
    @PostMapping("/add")
    public Result<?> addTask(@RequestBody Task task) {
        if (task.getProgress() == null) {
            task.setProgress(0);
        }
        if (task.getStatus() == null) {
            task.setStatus("in_progress");
        }
        taskService.save(task);
        log.info("新增任务 taskId={} assigneeId={} status={}", task.getId(), task.getAssigneeId(), task.getStatus());
        return Result.success("任务创建成功", null);
    }

    /**
     * 更新任务
     */
    @Operation(summary = "更新任务", description = "管理员专属；按 id 更新任务信息")
    @PutMapping("/update")
    public Result<?> updateTask(@RequestBody Task task) {
        taskService.updateById(task);
        log.info("更新任务 taskId={} status={}", task.getId(), task.getStatus());
        return Result.success("更新成功", null);
    }

    /**
     * 删除任务
     */
    @Operation(summary = "删除任务", description = "管理员专属")
    @DeleteMapping("/delete/{id}")
    public Result<?> deleteTask(@Parameter(description = "任务 ID", example = "1") @PathVariable Long id) {
        taskService.removeById(id);
        log.info("删除任务 taskId={}", id);
        return Result.success("删除成功", null);
    }
}
