package com.enterprise.controller.admin;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.enterprise.common.Result;
import com.enterprise.entity.Announcement;
import com.enterprise.service.AnnouncementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;

@Slf4j
@Tag(name = "公告管理", description = "公告查询、发布与维护")
@PreAuthorize("hasAuthority('announcement:manage')")
@RestController
@RequestMapping("/api/announcement")
public class AnnouncementAdminController {

    @Autowired
    private AnnouncementService announcementService;

    /**
     * 新增公告
     */
    @Operation(summary = "新增公告", description = "管理员专属；发布状态与发布时间由后端自动写入")
    @CacheEvict(cacheNames = "announcementDetail", allEntries = true)
    @PostMapping("/add")
    public Result<?> addAnnouncement(@RequestBody Announcement announcement) {
        announcement.setStatus(1);
        announcement.setPublishTime(LocalDateTime.now());
        announcementService.save(announcement);
        log.info("新增公告成功 announcementId={} title={}", announcement.getId(), announcement.getTitle());
        return Result.success("发布成功", announcement.getId());
    }

    /**
     * 更新公告
     */
    @Operation(summary = "更新公告", description = "管理员专属；按 id 更新公告内容")
    @CacheEvict(cacheNames = "announcementDetail", allEntries = true)
    @PutMapping("/update")
    public Result<?> updateAnnouncement(@RequestBody Announcement announcement) {
        announcementService.updateById(announcement);
        log.info("更新公告成功 announcementId={} title={}", announcement.getId(), announcement.getTitle());
        return Result.success("更新成功", null);
    }

    /**
     * 发布公告
     */
    @Operation(summary = "发布公告", description = "管理员专属；将指定公告状态置为已发布")
    @CacheEvict(cacheNames = "announcementDetail", allEntries = true)
    @PutMapping("/publish/{id}")
    public Result<?> publishAnnouncement(@Parameter(description = "公告 ID", example = "1") @PathVariable Long id) {
        Announcement announcement = announcementService.getById(id);
        if (announcement == null) {
            log.warn("发布公告失败：公告不存在 announcementId={}", id);
            return Result.error("公告不存在");
        }
        announcement.setStatus(1);
        announcementService.updateById(announcement);
        log.info("发布公告成功 announcementId={} title={}", id, announcement.getTitle());
        return Result.success("发布成功", null);
    }

    /**
     * 删除公告
     */
    @Operation(summary = "删除公告", description = "管理员专属")
    @CacheEvict(cacheNames = "announcementDetail", allEntries = true)
    @DeleteMapping("/delete/{id}")
    public Result<?> deleteAnnouncement(@Parameter(description = "公告 ID", example = "1") @PathVariable Long id) {
        announcementService.removeById(id);
        log.info("删除公告 announcementId={}", id);
        return Result.success("删除成功", null);
    }
}
