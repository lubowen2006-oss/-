import request from './request'

/**
 * WO-10B：审批中心 API 封装（全部复用 WO-10A 既有 59 条接口，不新增后端 path）。
 */

/** 我的待办/已办：scope=pending|done */
export function getMyApprovalTasks({ scope = 'pending', pageNum = 1, pageSize = 10 } = {}) {
  return request.get('/approval/tasks', { params: { scope, pageNum, pageSize } })
}

/** 审批时间线（申请人、节点审批人、管理员可见） */
export function getApprovalInstance(bizType, bizId) {
  return request.get(`/approval/instance/${bizType}/${bizId}`)
}

/** 单条审批：approved=true 通过、false 驳回（驳回意见至少 2 字） */
export function actApproval(taskId, approved, comment = '') {
  return request.post(`/approval/act/${taskId}`, { approved, comment })
}

/** 转交：只能转交给在职且具备 approval:act 的用户 */
export function transferApproval(taskId, toUserId, comment = '') {
  return request.post(`/approval/transfer/${taskId}`, { toUserId, comment })
}

/** 批量审批：逐条独立事务，允许部分成功，单次最多 50 条 */
export function batchActApproval(taskIds, approved, comment = '') {
  return request.post('/approval/batch-act', { taskIds, approved, comment })
}

/** 审批统计：{ pending, overdue, doneToday } */
export function getApprovalStats() {
  return request.get('/approval/stats')
}

/** 可转交人列表 */
export function getApprovalAssignees(taskId) {
  return request.get('/approval/assignees', { params: { taskId } })
}

/** 本人年度假期额度（year 可选，默认当前年） */
export function getLeaveBalances(year) {
  return request.get('/leave/balance', { params: year == null ? {} : { year } })
}
