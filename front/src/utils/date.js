export const ATTENDANCE_RULES = {
  workStart: '09:00',
  workEnd: '18:00'
}

export const ATTENDANCE_RULE_TEXT =
  `标准上班时间 ${ATTENDANCE_RULES.workStart}，下班时间 ${ATTENDANCE_RULES.workEnd}；` +
  `${ATTENDANCE_RULES.workStart} 后签到记为迟到，${ATTENDANCE_RULES.workEnd} 前签退记为早退；` +
  '须先签到再签退，每日各限一次。'

const WORK_START = ATTENDANCE_RULES.workStart
const WORK_END = ATTENDANCE_RULES.workEnd

/** 统一为 yyyy-MM-dd，兼容字符串 / 数组 / 带时间格式 */
export function normalizeDate(value) {
  if (!value) return ''
  if (Array.isArray(value)) {
    const [y, m, d] = value
    return `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`
  }
  return String(value).replace('T', ' ').substring(0, 10)
}

/** 判断日期是否属于指定月份 yyyy-MM */
export function isSameMonth(date, month) {
  if (!date || !month) return true
  return normalizeDate(date).startsWith(month)
}

/** 本地时间 yyyy-MM-dd HH:mm:ss */
export function formatLocalDateTime(date = new Date()) {
  const pad = (n) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

/** 从日期时间字符串提取 HH:mm */
export function extractTime(value) {
  if (!value) return null
  const str = String(value).replace('T', ' ')
  return str.length >= 16 ? str.substring(11, 16) : null
}

/** 根据上下班打卡时间判定考勤状态 */
export function resolveAttendanceStatus(clockInTime, clockOutTime) {
  if (!clockInTime) return '缺勤'

  const inTime = extractTime(clockInTime)
  const outTime = extractTime(clockOutTime)
  const late = inTime > WORK_START

  if (!outTime) {
    return late ? '迟到' : '正常'
  }

  const early = outTime < WORK_END
  const invalidDuration = String(clockInTime).replace('T', ' ') >= String(clockOutTime).replace('T', ' ')

  if (late && (early || invalidDuration)) return '迟到/早退'
  if (late) return '迟到'
  if (early || invalidDuration) return '早退'
  return '正常'
}

/** 统一显示日期时间（含时分秒） */
export function formatDateTime(value) {
  if (!value) return ''
  const str = String(value).replace('T', ' ')
  return str.length >= 19 ? str.substring(0, 19) : str
}

/** 当前月份 yyyy-MM */
export function getCurrentMonth(date = new Date()) {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  return `${y}-${m}`
}

/** 最近 N 个月列表（含当月），倒序由调用方决定 */
export function getRecentMonths(count = 6, date = new Date()) {
  return Array.from({ length: count }, (_, i) => {
    const d = new Date(date.getFullYear(), date.getMonth() - i, 1)
    return getCurrentMonth(d)
  })
}

/** 计算请假天数（按起止时间差，至少 1 天） */
export function calcLeaveDays(startDateTime, endDateTime) {
  const start = new Date(String(startDateTime).replace(' ', 'T'))
  const end = new Date(String(endDateTime).replace(' ', 'T'))
  const diffMs = end - start
  if (diffMs <= 0) return 0
  return Math.max(1, Math.ceil(diffMs / (1000 * 60 * 60 * 24)))
}

/** 解析日期时间（兼容 Date / 日期数组 / yyyy-MM-dd[ HH:mm:ss] / ISO），无效返回 null */
function parseLocalDateTime(value) {
  if (!value) return null
  if (value instanceof Date) {
    return Number.isNaN(value.getTime()) ? null : new Date(value.getTime())
  }
  if (Array.isArray(value)) {
    const [y, m, d, hh = 0, mm = 0, ss = 0] = value
    const parsed = new Date(Number(y), Number(m) - 1, Number(d), Number(hh), Number(mm), Number(ss))
    return Number.isNaN(parsed.getTime()) ? null : parsed
  }
  const parsed = new Date(String(value).replace(' ', 'T'))
  return Number.isNaN(parsed.getTime()) ? null : parsed
}

/**
 * WO-10B：计算工作日天数（排除周六/周日，包含首尾日期）。
 * end 早于 start 返回 0；与后端 WorkdayCalculator 口径一致，前端只做预览提示。
 */
export function calcWorkdays(startDateTime, endDateTime) {
  const start = parseLocalDateTime(startDateTime)
  const end = parseLocalDateTime(endDateTime)
  if (!start || !end || end < start) return 0

  let count = 0
  const cursor = new Date(start.getFullYear(), start.getMonth(), start.getDate())
  const last = new Date(end.getFullYear(), end.getMonth(), end.getDate())
  while (cursor <= last) {
    const day = cursor.getDay()
    if (day !== 0 && day !== 6) count += 1
    cursor.setDate(cursor.getDate() + 1)
  }
  return count
}
