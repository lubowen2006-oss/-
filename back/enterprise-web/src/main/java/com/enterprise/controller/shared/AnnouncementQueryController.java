package com.enterprise.controller.shared;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.entity.Announcement;
import com.enterprise.service.AnnouncementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;

@Slf4j
@Tag(name = "公告管理", description = "公告查询、发布与维护")
@RestController
@RequestMapping("/api/announcement")
public class AnnouncementQueryController {

    @Autowired
    private AnnouncementService announcementService;

    /**
     * 分页查询公告列表
     */
    @Operation(summary = "分页查询公告列表", description = "支持按公告类型与发布状态筛选")
    @GetMapping("/list")
    public Result<?> getAnnouncementList(
            @Parameter(description = "页码", example = "1") @RequestParam(defaultValue = "1") Integer pageNum,
            @Parameter(description = "每页条数", example = "10") @RequestParam(defaultValue = "10") Integer pageSize,
            @Parameter(description = "公告类型") @RequestParam(required = false) String type,
            @Parameter(description = "状态：1 已发布") @RequestParam(required = false) Integer status) {
        IPage<Announcement> result = announcementService.getAnnouncementPage(pageNum, pageSize, type, status);
        log.debug("分页查询公告 pageNum={} pageSize={} type={} status={} total={}",
                pageNum, pageSize, type, status, result.getTotal());
        return Result.success(result);
    }

    /**
     * 获取公告详情（WO-05：走 Redis 缓存）
     */
    @Operation(summary = "获取公告详情", description = "按 id 查询单条公告")
    @GetMapping("/{id}")
    public Result<?> getAnnouncementById(@Parameter(description = "公告 ID", example = "1") @PathVariable Long id) {
        Announcement announcement = announcementService.getAnnouncementDetail(id);
        log.debug("查询公告详情 announcementId={} found={}", id, announcement != null);
        return Result.success(announcement);
    }
}
