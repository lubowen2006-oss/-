package com.enterprise.controller.shared;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.service.LeaveRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@Slf4j
@Tag(name = "请假管理", description = "请假申请、审批、撤销与查询")
@RestController
@RequestMapping("/api/leave")
public class LeaveQueryController {

    @Autowired
    private LeaveRequestService leaveRequestService;

    /**
     * 分页查询请假记录
     */
    @Operation(summary = "分页查询请假记录", description = "管理员可查看全员；员工只能查看本人")
    @GetMapping("/list")
    public Result<?> getLeaveList(
            @Parameter(description = "页码", example = "1") @RequestParam(defaultValue = "1") Integer pageNum,
            @Parameter(description = "每页条数", example = "10") @RequestParam(defaultValue = "10") Integer pageSize,
            @Parameter(description = "申请人 ID，管理员可用") @RequestParam(required = false) Long userId,
            @Parameter(description = "审批状态：pending / approved / rejected / cancelled") @RequestParam(required = false) String status) {
        if (!"admin".equals(UserContext.getRole())) {
            userId = UserContext.getUserId();
        }
        IPage<LeaveRequest> result = leaveRequestService.getLeavePage(pageNum, pageSize, userId, status);
        log.debug("分页查询请假记录 pageNum={} pageSize={} userId={} status={} total={}",
                pageNum, pageSize, userId, status, result.getTotal());
        return Result.success(result);
    }
}
