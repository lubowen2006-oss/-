package com.enterprise.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.entity.Announcement;
import com.enterprise.mapper.AnnouncementMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WO-09：公告服务纯单元测试（详情命中 / 不存在 / 分页）。
 */
@ExtendWith(MockitoExtension.class)
class AnnouncementServiceImplTest {

    @Mock
    private AnnouncementMapper announcementMapper;

    private AnnouncementServiceImpl announcementService;

    @BeforeAll
    static void initMybatisPlusMetadata() {
        MybatisPlusTestSupport.initTableInfo(Announcement.class);
    }

    @BeforeEach
    void setUp() {
        announcementService = new AnnouncementServiceImpl();
        ReflectionTestUtils.setField(announcementService, "baseMapper", announcementMapper);
    }

    @Test
    @DisplayName("getAnnouncementDetail 命中时返回公告实体")
    void shouldReturnAnnouncement_whenDetailExists() {
        Announcement announcement = new Announcement();
        announcement.setId(1L);
        announcement.setTitle("年度体检通知");
        announcement.setStatus(1);
        when(announcementMapper.selectById(1L)).thenReturn(announcement);

        Announcement result = announcementService.getAnnouncementDetail(1L);

        assertThat(result).isSameAs(announcement);
        assertThat(result.getTitle()).isEqualTo("年度体检通知");
        verify(announcementMapper).selectById(1L);
    }

    @Test
    @DisplayName("getAnnouncementDetail 不存在时返回 null")
    void shouldReturnNull_whenDetailMissing() {
        when(announcementMapper.selectById(404L)).thenReturn(null);

        assertThat(announcementService.getAnnouncementDetail(404L)).isNull();
    }

    @Test
    @DisplayName("getAnnouncementPage 透传分页结果")
    void shouldReturnPage_whenGetAnnouncementPage() {
        Announcement announcement = new Announcement();
        announcement.setId(2L);
        announcement.setTitle("放假安排");
        Page<Announcement> page = new Page<>(1, 10);
        page.setRecords(List.of(announcement));
        page.setTotal(1);
        when(announcementMapper.selectPage(any(), any())).thenReturn(page);

        var result = announcementService.getAnnouncementPage(1, 10, "notice", 1);

        assertThat(result.getTotal()).isEqualTo(1);
        assertThat(result.getRecords()).containsExactly(announcement);
        verify(announcementMapper).selectPage(any(), any());
    }
}
