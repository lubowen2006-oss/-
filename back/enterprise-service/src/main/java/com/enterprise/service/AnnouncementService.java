package com.enterprise.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.enterprise.entity.Announcement;

public interface AnnouncementService extends IService<Announcement> {

    IPage<Announcement> getAnnouncementPage(Integer pageNum, Integer pageSize, String type, Integer status);

    /**
     * 公告详情；WO-05 起由 Redis 缓存。
     */
    Announcement getAnnouncementDetail(Long id);
}
