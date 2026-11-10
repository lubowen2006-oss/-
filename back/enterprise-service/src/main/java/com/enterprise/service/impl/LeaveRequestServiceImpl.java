package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.enterprise.entity.LeaveRequest;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.LeaveRequestMapper;
import com.enterprise.mapper.SysUserMapper;
import com.enterprise.service.LeaveRequestService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class LeaveRequestServiceImpl extends ServiceImpl<LeaveRequestMapper, LeaveRequest> implements LeaveRequestService {

    private final SysUserMapper sysUserMapper;

    public LeaveRequestServiceImpl(SysUserMapper sysUserMapper) {
        this.sysUserMapper = sysUserMapper;
    }

    @Override
    public IPage<LeaveRequest> getLeavePage(Integer pageNum, Integer pageSize, Long userId, String status) {
        LambdaQueryWrapper<LeaveRequest> wrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            wrapper.eq(LeaveRequest::getUserId, userId);
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(LeaveRequest::getStatus, status);
        }
        wrapper.orderByDesc(LeaveRequest::getCreateTime);
        Page<LeaveRequest> page = new Page<>(pageNum, pageSize);
        IPage<LeaveRequest> result = page(page, wrapper);
        fillApproverNames(result.getRecords());
        log.debug("查询请假分页 pageNum={} pageSize={} userId={} status={} total={}",
                pageNum, pageSize, userId, status, result.getTotal());
        return result;
    }

    /**
     * 按 approverId 批量回填审批人姓名，避免列表逐行查库（N+1）。
     * 待审批记录 approver_id 为空，approverName 保持 null，由前端显示占位符。
     */
    private void fillApproverNames(List<LeaveRequest> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Set<Long> approverIds = records.stream()
                .map(LeaveRequest::getApproverId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (approverIds.isEmpty()) {
            return;
        }
        Map<Long, String> nameById = sysUserMapper.selectBatchIds(approverIds).stream()
                .collect(Collectors.toMap(SysUser::getId,
                        user -> user.getRealName() == null ? "" : user.getRealName(),
                        (first, second) -> first));
        records.forEach(record -> {
            if (record.getApproverId() != null) {
                record.setApproverName(nameById.get(record.getApproverId()));
            }
        });
    }
}
