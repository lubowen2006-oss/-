package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.enterprise.entity.Announcement;
import com.enterprise.mapper.AnnouncementMapper;
import com.enterprise.service.AnnouncementService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Slf4j
@Service
public class AnnouncementServiceImpl extends ServiceImpl<AnnouncementMapper, Announcement> implements AnnouncementService {

    @Override
    public IPage<Announcement> getAnnouncementPage(Integer pageNum, Integer pageSize, String type, Integer status) {
        LambdaQueryWrapper<Announcement> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(type)) {
            wrapper.eq(Announcement::getType, type);
        }
        if (status != null) {
            wrapper.eq(Announcement::getStatus, status);
        }
        wrapper.orderByDesc(Announcement::getCreateTime);
        Page<Announcement> page = new Page<>(pageNum, pageSize);
        IPage<Announcement> result = page(page, wrapper);
        log.debug("查询公告分页 pageNum={} pageSize={} type={} status={} total={}",
                pageNum, pageSize, type, status, result.getTotal());
        return result;
    }

    /**
     * 公告详情。缓存 30 分钟，key=ent:cache:announcementDetail:{id}。
     */
    @Override
    @Cacheable(cacheNames = "announcementDetail", key = "#id.toString()", unless = "#result == null")
    public Announcement getAnnouncementDetail(Long id) {
        log.debug("[cache-miss] announcementDetail id={}", id);
        return getById(id);
    }
}
