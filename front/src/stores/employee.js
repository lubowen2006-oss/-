import { defineStore } from 'pinia'
import { ref } from 'vue'
import request from '../api/request'
import {
  formatDateTime,
  formatLocalDateTime,
  resolveAttendanceStatus,
  normalizeDate,
  isSameMonth
} from '../utils/date'

export const useEmployeeStore = defineStore('employee', () => {
  // ========== 部门数据 ==========
  const departments = ref([])

  function syncDepartmentMemberCounts() {
    if (departments.value.length === 0) return
    departments.value = departments.value.map(dept => {
      const count = employees.value.filter(
        e => String(e.departmentId) === String(dept.id) && e.statusCode === 1
      ).length
      return { ...dept, memberCount: count, employeeCount: count }
    })
  }

  async function fetchDepartments() {
    const res = await request.get('/department/list')
    departments.value = (res.data || []).map(d => ({
      ...d,
      memberCount: Number(d.employeeCount) || 0,
      employeeCount: Number(d.employeeCount) || 0
    }))
    if (employees.value.length > 0) {
      syncDepartmentMemberCounts()
    }
    return departments.value
  }

  async function addDepartment(dept) {
    const res = await request.post('/department/add', {
      name: dept.name,
      description: dept.description,
      managerId: dept.managerId || null
    })
    await fetchDepartments()
    return res
  }

  async function updateDepartment(id, updates) {
    const res = await request.put('/department/update', { id, ...updates })
    await fetchDepartments()
    return res
  }

  async function deleteDepartment(id) {
    const res = await request.delete(`/department/delete/${id}`)
    await fetchDepartments()
    return res
  }

  // ========== 员工/用户数据 ==========
  const employees = ref([])

  async function fetchEmployees() {
    // 确保部门数据先加载，避免员工部门名显示为"未分配"
    if (departments.value.length === 0) {
      await fetchDepartments()
    }
    const res = await request.get('/user/list', { params: { pageNum: 1, pageSize: 100 } })
    const page = res.data
    employees.value = (page?.records || []).map(u => ({
      id: u.id,
      username: u.username || '',
      name: u.realName || u.username,
      department: getDepartmentName(u.departmentId),
      departmentId: u.departmentId,
      position: u.position || '',
      email: u.email || '',
      phone: u.phone || '',
      status: u.status === 1 ? '在职' : '离职',
      statusCode: u.status,
      joinDate: u.createTime ? u.createTime.substring(0, 10) : '',
      avatar: u.avatar || '',
      gender: u.gender || '',
      role: u.role || 'employee'
    }))
    syncDepartmentMemberCounts()
    return employees.value
  }

  function getDepartmentName(departmentId) {
    if (departmentId == null || departmentId === '') return '未分配'
    const dept = departments.value.find(d => String(d.id) === String(departmentId))
    return dept ? dept.name : '未分配'
  }

  function getEmployeeInfo(employeeId) {
    return employees.value.find(e => String(e.id) === String(employeeId))
  }

  function getDepartmentEmployees(departmentName) {
    return employees.value.filter(e => e.department === departmentName)
  }

  // ========== 考勤数据 ==========
  const attendanceRecords = ref([])

  async function fetchAttendance(userId, month) {
    const params = { pageNum: 1, pageSize: 200 }
    if (userId) params.userId = userId
    if (month) params.month = month
    const res = await request.get('/attendance/list', { params })
    const records = res.data?.records || []
    attendanceRecords.value = records.map(r => ({
      id: r.id,
      employeeId: Number(r.userId),
      date: normalizeDate(r.attendanceDate),
      clockIn: r.clockInTime ? r.clockInTime.substring(11, 16) : '--',
      clockOut: r.clockOutTime ? r.clockOutTime.substring(11, 16) : '--',
      workHours: calcWorkHours(r.clockInTime, r.clockOutTime),
      status: resolveAttendanceStatus(r.clockInTime, r.clockOutTime)
    }))
    return attendanceRecords.value
  }

  function calcWorkHours(clockIn, clockOut) {
    if (!clockIn || !clockOut) return 0
    const inTime = new Date(String(clockIn).replace(' ', 'T'))
    const outTime = new Date(String(clockOut).replace(' ', 'T'))
    const hours = (outTime - inTime) / (1000 * 60 * 60)
    if (!Number.isFinite(hours) || hours <= 0) return 0
    return Number(hours.toFixed(1))
  }

  function getAttendanceRecords(employeeId, month) {
    let records = attendanceRecords.value
    if (employeeId != null && employeeId !== '') {
      records = records.filter(r => String(r.employeeId) === String(employeeId))
    }
    if (month) {
      records = records.filter(r => isSameMonth(r.date, month))
    }
    return records.slice().sort((a, b) => String(b.date).localeCompare(String(a.date)))
  }

  async function clockIn(userId) {
    const now = new Date()
    const dateStr = `${now.getFullYear()}-${String(now.getMonth()+1).padStart(2,'0')}-${String(now.getDate()).padStart(2,'0')}`
    const timeStr = formatLocalDateTime(now)
    const res = await request.post('/attendance/clock-in', {
      userId,
      attendanceDate: dateStr,
      clockInTime: timeStr
    })
    return res
  }

  async function clockOut(attendanceId, userId) {
    const now = new Date()
    const timeStr = formatLocalDateTime(now)
    const res = await request.put(`/attendance/clock-out/${attendanceId}`, {
      clockOutTime: timeStr
    })
    if (userId) {
      await fetchAttendance(userId)
    }
    return res
  }

  async function deleteAttendance(id, userId, month) {
    const res = await request.delete(`/attendance/delete/${id}`)
    await fetchAttendance(userId ?? null, month ?? null)
    return res
  }

  // ========== 请假数据 ==========
  const leaveRecords = ref([])

  function mapLeaveStatus(status, approverComment) {
    if (status === 'cancelled' || (status === 'rejected' && approverComment === '用户撤销')) {
      return '已撤销'
    }
    if (status === 'pending') return '待审批'
    if (status === 'approved') return '已批准'
    if (status === 'rejected') return '已拒绝'
    return status || '待审批'
  }

  async function ensureEmployeesLoaded() {
    try {
      const { role } = JSON.parse(localStorage.getItem('userInfo') || '{}')
      if (role !== 'admin') return
    } catch {
      return
    }
    if (employees.value.length === 0) {
      await fetchEmployees()
    }
  }

  async function fetchLeaveRecords(userId) {
    await ensureEmployeesLoaded()
    const params = { pageNum: 1, pageSize: 200 }
    if (userId) params.userId = userId
    const res = await request.get('/leave/list', { params })
    const records = res.data?.records || []
    leaveRecords.value = records.map(r => ({
      id: r.id,
      employeeId: Number(r.userId),
      employeeName: r.employeeName || getEmployeeName(r.userId) || '',
      type: r.leaveType || '',
      startDate: formatDateTime(r.startDate),
      endDate: formatDateTime(r.endDate),
      days: r.days,
      reason: r.reason || '',
      status: mapLeaveStatus(r.status, r.approverComment),
      approver: r.approverName || (r.approverId ? getEmployeeName(r.approverId) : ''),
      approvalNode: r.approvalNode || 0,
      approvalTotal: r.approvalTotal || 0
    }))
    return leaveRecords.value
  }

  function getEmployeeName(userId) {
    const emp = employees.value.find(e => String(e.id) === String(userId))
    return emp ? emp.name : ''
  }

  function getLeaveRecords(employeeId) {
    if (employeeId != null && employeeId !== '') {
      return leaveRecords.value.filter(r => String(r.employeeId) === String(employeeId))
    }
    return leaveRecords.value
  }

  async function submitLeaveRequest(record) {
    const res = await request.post('/leave/apply', {
      userId: record.employeeId,
      employeeName: record.employeeName,
      leaveType: record.type,
      startDate: record.startDate,
      endDate: record.endDate,
      days: record.days,
      reason: record.reason
    })
    await fetchLeaveRecords(record.employeeId)
    return res
  }

  async function approveLeave(leaveId, approved, comment) {
    const record = leaveRecords.value.find(r => r.id === leaveId)
    if (!record) return
    const status = approved ? 'approved' : 'rejected'
    const res = await request.put(`/leave/approve/${leaveId}`, {
      status,
      approverComment: comment || '',
      approverId: JSON.parse(localStorage.getItem('userInfo') || '{}').id || 1
    })
    await fetchLeaveRecords()
    return res
  }

  async function deleteLeave(id) {
    const res = await request.delete(`/leave/delete/${id}`)
    await fetchLeaveRecords()
    return res
  }

  async function cancelLeave(id) {
    const record = leaveRecords.value.find(r => r.id === id)
    const res = await request.put(`/leave/cancel/${id}`)
    await fetchLeaveRecords(record?.employeeId)
    return res
  }

  // ========== 工资数据 ==========
  const salaryRecords = ref([])

  async function fetchSalaryRecords(userId) {
    const params = { pageNum: 1, pageSize: 200 }
    if (userId) params.userId = userId
    const res = await request.get('/salary/list', { params })
    const records = res.data?.records || []
    salaryRecords.value = records.map(r => ({
      id: r.id,
      employeeId: r.userId,
      month: r.month,
      baseSalary: Number(r.baseSalary) || 0,
      overtimePay: Number(r.overtimePay) || 0,
      bonus: Number(r.bonus) || 0,
      socialInsurance: Number(r.socialInsurance) || 0,
      housingFund: Number(r.housingFund) || 0,
      tax: Number(r.tax) || 0,
      netSalary: Number(r.netSalary) || 0,
      status: r.status === 'paid' ? '已发放' : '待发放',
      payDate: r.payDate || ''
    }))
    return salaryRecords.value
  }

  function getSalaryRecords(employeeId) {
    if (employeeId == null || employeeId === '') return salaryRecords.value
    return salaryRecords.value.filter(r => String(r.employeeId) === String(employeeId))
  }

  async function addSalary(salary) {
    const res = await request.post('/salary/add', salary)
    await fetchSalaryRecords()
    return res
  }

  async function updateSalary(id, updates) {
    const res = await request.put('/salary/update', { id, ...updates })
    await fetchSalaryRecords()
    return res
  }

  async function deleteSalary(id) {
    const res = await request.delete(`/salary/delete/${id}`)
    await fetchSalaryRecords()
    return res
  }

  // ========== 工作日志 ==========
  const workLogs = ref([])

  async function fetchWorkLogs(userId) {
    const params = { pageNum: 1, pageSize: 200 }
    if (userId) params.userId = userId
    const res = await request.get('/worklog/list', { params })
    const records = res.data?.records || []
    workLogs.value = records.map(r => ({
      id: r.id,
      employeeId: r.userId,
      date: r.logDate,
      content: r.content || '',
      status: r.status === 'submitted' ? '已提交' : r.status
    }))
    return workLogs.value
  }

  function getWorkLogs(employeeId) {
    if (employeeId == null || employeeId === '') return workLogs.value
    return workLogs.value.filter(r => String(r.employeeId) === String(employeeId))
  }

  async function submitWorkLog(log) {
    const res = await request.post('/worklog/add', {
      userId: log.employeeId,
      logDate: log.date,
      content: log.content
    })
    await fetchWorkLogs(log.employeeId)
    return res
  }

  async function updateWorkLog(id, updates, userId) {
    const res = await request.put('/worklog/update', { id, ...updates })
    if (userId) await fetchWorkLogs(userId)
    return res
  }

  async function deleteWorkLog(id, userId) {
    const res = await request.delete(`/worklog/delete/${id}`)
    if (userId) await fetchWorkLogs(userId)
    else await fetchWorkLogs()
    return res
  }

  // ========== 公告数据 ==========
  const announcements = ref([])

  async function fetchAnnouncements(status) {
    const params = { pageNum: 1, pageSize: 100 }
    if (status !== undefined) params.status = status
    const res = await request.get('/announcement/list', { params })
    const records = res.data?.records || []
    announcements.value = records.map(a => ({
      id: a.id,
      title: a.title,
      content: a.content || '',
      type: a.type === 'important' ? '重要' : '通知',
      status: a.status,
      publishDate: a.publishTime ? a.publishTime.substring(0, 10) : (a.createTime ? a.createTime.substring(0, 10) : ''),
      publisher: a.publisherName || '',
      views: 0
    }))
    return announcements.value
  }

  function parseAttachments(raw) {
    if (!raw) return []
    if (Array.isArray(raw)) return raw
    try {
      const parsed = JSON.parse(raw)
      return Array.isArray(parsed) ? parsed : []
    } catch {
      return String(raw).split(',').map(s => s.trim()).filter(Boolean)
    }
  }

  // ========== 报销记录 ==========
  const reimbursementRecords = ref([])

  async function fetchReimbursementRecords(userId) {
    await ensureEmployeesLoaded()
    const params = { pageNum: 1, pageSize: 200 }
    if (userId) params.userId = userId
    const res = await request.get('/reimbursement/list', { params })
    const records = res.data?.records || []
    reimbursementRecords.value = records.map(r => ({
      id: r.id,
      employeeId: r.userId,
      employeeName: r.employeeName || getEmployeeName(r.userId) || '',
      type: r.type || '',
      amount: Number(r.amount) || 0,
      date: r.createTime ? r.createTime.substring(0, 10) : '',
      reason: r.reason || '',
      attachments: parseAttachments(r.attachments),
      status: r.status === 'pending' ? '待审批' : r.status === 'approved' ? '已批准' : '已拒绝',
      approver: r.approverName || (r.approverId ? getEmployeeName(r.approverId) : ''),
      approvalNode: r.approvalNode || 0,
      approvalTotal: r.approvalTotal || 0
    }))
    return reimbursementRecords.value
  }

  async function approveReimbursement(recordId, approved, comment) {
    const status = approved ? 'approved' : 'rejected'
    const res = await request.put(`/reimbursement/approve/${recordId}`, {
      status,
      approverComment: comment || '',
      approverId: JSON.parse(localStorage.getItem('userInfo') || '{}').id || 1
    })
    await fetchReimbursementRecords()
    return res
  }

  async function addReimbursement(record) {
    const res = await request.post('/reimbursement/add', {
      userId: record.userId,
      employeeName: record.employeeName,
      type: record.type,
      amount: record.amount,
      reason: record.reason,
      attachments: JSON.stringify(record.attachments || [])
    })
    await fetchReimbursementRecords(record.userId)
    return res
  }

  async function deleteReimbursement(id) {
    const res = await request.delete(`/reimbursement/delete/${id}`)
    await fetchReimbursementRecords()
    return res
  }

  // ========== 任务数据 ==========
  const tasks = ref([])

  async function fetchTasks(assigneeId) {
    const params = { pageNum: 1, pageSize: 200 }
    if (assigneeId) params.assigneeId = assigneeId
    const res = await request.get('/task/list', { params })
    const records = res.data?.records || []
    tasks.value = records.map(t => ({
      id: t.id,
      title: t.title,
      assignee: t.assigneeName || '',
      assigneeId: t.assigneeId,
      department: t.department || '',
      priority: t.priority === 'high' ? '高' : t.priority === 'urgent' ? '紧急' : t.priority === 'low' ? '低' : '中',
      startDate: t.startDate,
      endDate: t.endDate,
      progress: t.progress || 0,
      status: t.status === 'completed' ? '已完成' : t.status === 'pending' ? '未开始' : '进行中'
    }))
    return tasks.value
  }

  async function addTask(task) {
    const priorityMap = { '高': 'high', '中': 'medium', '低': 'low', '紧急': 'urgent' }
    const res = await request.post('/task/add', {
      title: task.title,
      assigneeId: task.assigneeId,
      assigneeName: task.assignee,
      department: task.department,
      priority: priorityMap[task.priority] || 'medium',
      startDate: task.startDate,
      endDate: task.endDate,
      description: task.description || ''
    })
    await fetchTasks()
    return res
  }

  async function updateTask(id, updates) {
    const res = await request.put('/task/update', { id, ...updates })
    await fetchTasks()
    return res
  }

  async function deleteTask(id) {
    const res = await request.delete(`/task/delete/${id}`)
    await fetchTasks()
    return res
  }

  function reset() {
    departments.value = []
    employees.value = []
    attendanceRecords.value = []
    leaveRecords.value = []
    salaryRecords.value = []
    workLogs.value = []
    announcements.value = []
    reimbursementRecords.value = []
    tasks.value = []
  }

  return {
    // 部门
    departments,
    fetchDepartments,
    addDepartment,
    updateDepartment,
    deleteDepartment,
    // 员工
    employees,
    fetchEmployees,
    getEmployeeInfo,
    getEmployeeName,
    getDepartmentEmployees,
    getDepartmentName,
    reset,
    // 考勤
    attendanceRecords,
    fetchAttendance,
    getAttendanceRecords,
    clockIn,
    clockOut,
    deleteAttendance,
    // 请假
    leaveRecords,
    fetchLeaveRecords,
    getLeaveRecords,
    submitLeaveRequest,
    approveLeave,
    deleteLeave,
    cancelLeave,
    // 工资
    salaryRecords,
    fetchSalaryRecords,
    getSalaryRecords,
    addSalary,
    updateSalary,
    deleteSalary,
    // 工作日志
    workLogs,
    fetchWorkLogs,
    getWorkLogs,
    submitWorkLog,
    updateWorkLog,
    deleteWorkLog,
    // 公告
    announcements,
    fetchAnnouncements,
    // 报销
    reimbursementRecords,
    fetchReimbursementRecords,
    approveReimbursement,
    addReimbursement,
    deleteReimbursement,
    // 任务
    tasks,
    fetchTasks,
    addTask,
    updateTask,
    deleteTask
  }
})
