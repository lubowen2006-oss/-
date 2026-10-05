package com.enterprise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.entity.SysAuditEvent;
import org.apache.ibatis.annotations.Mapper;

/**
 * WO-07：审批审计事件 Mapper。
 */
@Mapper
public interface SysAuditEventMapper extends BaseMapper<SysAuditEvent> {
}
