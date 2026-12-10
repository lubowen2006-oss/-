import request from './request'

/**
 * 调用 Spring AI 生成/润色
 * @param {{ scene: string, content?: string, context?: object }} payload
 */
export function aiGenerate(payload) {
  return request.post('/ai/generate', payload)
}

/**
 * 企业 AI 对话（含数据库业务上下文）
 * @param {{ message: string, history?: Array<{role: string, content: string}> }} payload
 */
export function aiChat(payload) {
  return request.post('/ai/chat', payload)
}

/**
 * WO-11：审批风险研判
 * 只传 taskId，业务事实由后端按任务读取，避免前端伪造金额/天数/额度。
 * @param {number} taskId
 */
export function approvalAdvice(taskId) {
  return request.post('/ai/approval-advice', { taskId })
}
