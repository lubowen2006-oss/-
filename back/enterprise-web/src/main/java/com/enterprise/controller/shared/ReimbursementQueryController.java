package com.enterprise.controller.shared;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.entity.Reimbursement;
import com.enterprise.service.ReimbursementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.Map;

@Slf4j
@Tag(name = "报销管理", description = "报销申请、审批与查询")
@RestController
@RequestMapping("/api/reimbursement")
public class ReimbursementQueryController {

    @Autowired
    private ReimbursementService reimbursementService;

    /**
     * 分页查询报销记录
     */
    @Operation(summary = "分页查询报销记录", description = "管理员可查看全员；员工只能查看本人。可按状态筛选")
    @GetMapping("/list")
    public Result<?> getReimbursementList(
            @Parameter(description = "页码", example = "1") @RequestParam(defaultValue = "1") Integer pageNum,
            @Parameter(description = "每页条数", example = "10") @RequestParam(defaultValue = "10") Integer pageSize,
            @Parameter(description = "申请人 ID，管理员可用") @RequestParam(required = false) Long userId,
            @Parameter(description = "审批状态：pending / approved / rejected") @RequestParam(required = false) String status) {
        // 非管理员只能查看自己的报销记录
        if (!"admin".equals(UserContext.getRole())) {
            userId = UserContext.getUserId();
        }
        IPage<Reimbursement> result = reimbursementService.getReimbursementPage(pageNum, pageSize, userId, status);
        log.debug("分页查询报销记录 pageNum={} pageSize={} userId={} status={} total={}",
                pageNum, pageSize, userId, status, result.getTotal());
        return Result.success(result);
    }
}
