package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.enterprise.entity.Reimbursement;
import com.enterprise.entity.SysUser;
import com.enterprise.mapper.ReimbursementMapper;
import com.enterprise.mapper.SysUserMapper;
import com.enterprise.service.ReimbursementService;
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
public class ReimbursementServiceImpl extends ServiceImpl<ReimbursementMapper, Reimbursement> implements ReimbursementService {

    private final SysUserMapper sysUserMapper;

    public ReimbursementServiceImpl(SysUserMapper sysUserMapper) {
        this.sysUserMapper = sysUserMapper;
    }

    @Override
    public IPage<Reimbursement> getReimbursementPage(Integer pageNum, Integer pageSize, Long userId, String status) {
        LambdaQueryWrapper<Reimbursement> wrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            wrapper.eq(Reimbursement::getUserId, userId);
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(Reimbursement::getStatus, status);
        }
        wrapper.orderByDesc(Reimbursement::getCreateTime);
        Page<Reimbursement> page = new Page<>(pageNum, pageSize);
        IPage<Reimbursement> result = page(page, wrapper);
        fillApproverNames(result.getRecords());
        log.debug("查询报销分页 pageNum={} pageSize={} userId={} status={} total={}",
                pageNum, pageSize, userId, status, result.getTotal());
        return result;
    }

    /**
     * 按 approverId 批量回填审批人姓名，避免列表逐行查库（N+1）。
     * 待审批记录 approver_id 为空，approverName 保持 null，由前端显示占位符。
     */
    private void fillApproverNames(List<Reimbursement> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Set<Long> approverIds = records.stream()
                .map(Reimbursement::getApproverId)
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
