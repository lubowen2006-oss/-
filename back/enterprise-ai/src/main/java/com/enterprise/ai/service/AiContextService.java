package com.enterprise.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.enterprise.common.context.UserContext;
import com.enterprise.entity.*;
import com.enterprise.service.AnnouncementService;
import com.enterprise.service.AttendanceService;
import com.enterprise.service.DepartmentService;
import com.enterprise.service.LeaveRequestService;
import com.enterprise.service.ReimbursementService;
import com.enterprise.service.SalaryService;
import com.enterprise.service.SysUserService;
import com.enterprise.service.WorkLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 为 AI 助手组装当前用户可见的数据库业务快照
 */
@Service
public class AiContextService {

    private static final int LIMIT = 15;
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private SysUserService sysUserService;
    @Autowired
    private DepartmentService departmentService;
    @Autowired
    private LeaveRequestService leaveRequestService;
    @Autowired
    private AttendanceService attendanceService;
    @Autowired
    private SalaryService salaryService;
    @Autowired
    private WorkLogService workLogService;
    @Autowired
    private ReimbursementService reimbursementService;
    @Autowired
    private AnnouncementService announcementService;

    public String buildContextSnapshot() {
        Long userId = UserContext.getUserId();
        String role = UserContext.getRole();
        if (userId == null) {
            return "（未获取到登录用户信息）";
        }

        SysUser user = sysUserService.getById(userId);
        if (user == null) {
            return "（用户不存在）";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("数据快照时间：").append(LocalDate.now()).append("\n");
        sb.append("当前用户：").append(nullToEmpty(user.getRealName()))
                .append("（").append(nullToEmpty(user.getUsername())).append("）\n");
        sb.append("角色：").append("admin".equals(role) ? "管理员" : "员工").append("\n");
        sb.append("部门：").append(resolveDepartmentName(user.getDepartmentId())).append("\n");
        sb.append("职位：").append(nullToEmpty(user.getPosition())).append("\n\n");

        if ("admin".equals(role)) {
            appendAdminOverview(sb);
        }

        appendAnnouncements(sb);
        appendLeaveRecords(sb, userId, role);
        appendAttendance(sb, userId, role);
        appendSalary(sb, userId, role);
        appendWorkLogs(sb, userId, role);
        appendReimbursements(sb, userId, role);

        return sb.toString();
    }

    private void appendAdminOverview(StringBuilder sb) {
        long empCount = sysUserService.count(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRole, "employee")
                .eq(SysUser::getStatus, 1));
        long pendingLeave = leaveRequestService.count(new LambdaQueryWrapper<LeaveRequest>()
                .eq(LeaveRequest::getStatus, "pending"));
        long pendingReimb = reimbursementService.count(new LambdaQueryWrapper<Reimbursement>()
                .eq(Reimbursement::getStatus, "pending"));

        sb.append("【管理概览】\n");
        sb.append("- 在职员工数：").append(empCount).append("\n");
        sb.append("- 待审批请假：").append(pendingLeave).append(" 条\n");
        sb.append("- 待审批报销：").append(pendingReimb).append(" 条\n");

        List<Department> depts = departmentService.list(
                new LambdaQueryWrapper<Department>().orderByAsc(Department::getId).last("LIMIT 20"));
        if (!depts.isEmpty()) {
            sb.append("- 部门列表：");
            sb.append(depts.stream()
                    .map(d -> d.getName() + "(" + (d.getEmployeeCount() != null ? d.getEmployeeCount() : 0) + "人)")
                    .collect(Collectors.joining("、")));
            sb.append("\n");
        }
        sb.append("\n");
    }

    private void appendAnnouncements(StringBuilder sb) {
        var page = announcementService.getAnnouncementPage(1, 8, null, 1);
        sb.append("【最新公告（已发布）】\n");
        if (page.getRecords().isEmpty()) {
            sb.append("（暂无）\n\n");
            return;
        }
        for (Announcement a : page.getRecords()) {
            sb.append("- [").append(mapAnnouncementType(a.getType())).append("] ")
                    .append(a.getTitle());
            if (a.getPublishTime() != null) {
                sb.append("（").append(a.getPublishTime().format(DT)).append("）");
            }
            sb.append("\n  ").append(truncate(a.getContent(), 120)).append("\n");
        }
        sb.append("\n");
    }

    private void appendLeaveRecords(StringBuilder sb, Long userId, String role) {
        Long queryUserId = "admin".equals(role) ? null : userId;
        var page = leaveRequestService.getLeavePage(1, LIMIT, queryUserId, null);
        sb.append("admin".equals(role) ? "【请假记录（全公司最近）】\n" : "【我的请假记录】\n");
        if (page.getRecords().isEmpty()) {
            sb.append("（暂无）\n\n");
            return;
        }
        for (LeaveRequest r : page.getRecords()) {
            sb.append("- ").append(nullToEmpty(r.getEmployeeName()))
                    .append(" ").append(nullToEmpty(r.getLeaveType()))
                    .append(" ").append(r.getDays()).append("天 ")
                    .append(mapLeaveStatus(r.getStatus()))
                    .append(" | ").append(formatDateTime(r.getStartDate()))
                    .append(" ~ ").append(formatDateTime(r.getEndDate()));
            if (r.getReason() != null && !r.getReason().isBlank()) {
                sb.append(" | 原因：").append(truncate(r.getReason(), 60));
            }
            sb.append("\n");
        }
        sb.append("\n");
    }

    private void appendAttendance(StringBuilder sb, Long userId, String role) {
        Long queryUserId = "admin".equals(role) ? null : userId;
        String month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"));
        var page = attendanceService.getAttendancePage(1, LIMIT, queryUserId, month);
        sb.append("admin".equals(role)
                ? "【本月考勤（全公司最近）】\n"
                : "【我的本月考勤】\n");
        if (page.getRecords().isEmpty()) {
            sb.append("（暂无）\n\n");
            return;
        }
        for (Attendance a : page.getRecords()) {
            sb.append("- 用户ID").append(a.getUserId())
                    .append(" ").append(a.getAttendanceDate())
                    .append(" 签到:").append(formatDateTime(a.getClockInTime()))
                    .append(" 签退:").append(formatDateTime(a.getClockOutTime()))
                    .append(" ").append(mapAttendanceStatus(a.getStatus()))
                    .append("\n");
        }
        sb.append("\n");
    }

    private void appendSalary(StringBuilder sb, Long userId, String role) {
        Long queryUserId = "admin".equals(role) ? null : userId;
        var page = salaryService.getSalaryPage(1, LIMIT, queryUserId, null);
        sb.append("admin".equals(role) ? "【工资记录（最近）】\n" : "【我的工资记录】\n");
        if (page.getRecords().isEmpty()) {
            sb.append("（暂无）\n\n");
            return;
        }
        for (Salary s : page.getRecords()) {
            sb.append("- 用户ID").append(s.getUserId())
                    .append(" ").append(s.getMonth())
                    .append(" 实发:").append(s.getNetSalary())
                    .append("元 状态:").append(mapSalaryStatus(s.getStatus()))
                    .append("\n");
        }
        sb.append("\n");
    }

    private void appendWorkLogs(StringBuilder sb, Long userId, String role) {
        Long queryUserId = "admin".equals(role) ? null : userId;
        var page = workLogService.getWorkLogPage(1, LIMIT, queryUserId);
        sb.append("admin".equals(role) ? "【工作日志（最近）】\n" : "【我的工作日志】\n");
        if (page.getRecords().isEmpty()) {
            sb.append("（暂无）\n\n");
            return;
        }
        for (WorkLog w : page.getRecords()) {
            sb.append("- 用户ID").append(w.getUserId())
                    .append(" ").append(w.getLogDate())
                    .append(" ").append(truncate(w.getContent(), 80))
                    .append("\n");
        }
        sb.append("\n");
    }

    private void appendReimbursements(StringBuilder sb, Long userId, String role) {
        Long queryUserId = "admin".equals(role) ? null : userId;
        var page = reimbursementService.getReimbursementPage(1, LIMIT, queryUserId, null);
        sb.append("admin".equals(role) ? "【报销记录（最近）】\n" : "【我的报销记录】\n");
        if (page.getRecords().isEmpty()) {
            sb.append("（暂无）\n\n");
            return;
        }
        for (Reimbursement r : page.getRecords()) {
            sb.append("- ").append(nullToEmpty(r.getEmployeeName()))
                    .append(" ").append(nullToEmpty(r.getType()))
                    .append(" ").append(r.getAmount()).append("元 ")
                    .append(mapReimbursementStatus(r.getStatus()));
            if (r.getReason() != null && !r.getReason().isBlank()) {
                sb.append(" | ").append(truncate(r.getReason(), 50));
            }
            sb.append("\n");
        }
        sb.append("\n");
    }

    private String resolveDepartmentName(Long departmentId) {
        if (departmentId == null) {
            return "未分配";
        }
        Department dept = departmentService.getById(departmentId);
        return dept != null ? dept.getName() : "未分配";
    }

    private String mapLeaveStatus(String status) {
        if (status == null) return "未知";
        return switch (status) {
            case "pending" -> "待审批";
            case "approved" -> "已批准";
            case "rejected" -> "已拒绝";
            case "cancelled" -> "已撤销";
            default -> status;
        };
    }

    private String mapAttendanceStatus(String status) {
        if (status == null) return "未知";
        return switch (status) {
            case "normal" -> "正常";
            case "late" -> "迟到";
            case "early" -> "早退";
            case "absent" -> "缺勤";
            default -> status;
        };
    }

    private String mapSalaryStatus(String status) {
        if (status == null) return "未知";
        return "paid".equals(status) ? "已发放" : "待发放";
    }

    private String mapReimbursementStatus(String status) {
        if (status == null) return "未知";
        return switch (status) {
            case "pending" -> "待审批";
            case "approved" -> "已批准";
            case "rejected" -> "已拒绝";
            default -> status;
        };
    }

    private String mapAnnouncementType(String type) {
        if ("important".equals(type)) return "重要";
        return "通知";
    }

    private String formatDateTime(java.time.LocalDateTime dt) {
        return dt == null ? "--" : dt.format(DT);
    }

    private String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        String t = s.replace("\n", " ").trim();
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }
}
