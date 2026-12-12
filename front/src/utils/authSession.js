/**
 * 登录态存储（按标签页隔离）。
 *
 * <p>token 与用户信息存 sessionStorage：同一浏览器不同标签页可以分别登录
 * 不同账号，互不覆盖；刷新保留，关闭标签页后失效。避免此前 localStorage
 * 全浏览器共享导致「最后登录的账号决定所有标签页接口身份」的串号问题。</p>
 */
const TOKEN_KEY = 'token'
const USER_KEY = 'userInfo'

function session() {
  return window.sessionStorage
}

/** 读取当前标签页 token；不存在返回空串。 */
export function getToken() {
  try {
    return session().getItem(TOKEN_KEY) || ''
  } catch {
    return ''
  }
}

/**
 * 读取当前标签页用户信息。
 * 兼容旧缓存：没有 permissions 时补空数组；JSON 损坏时清空登录态。
 */
export function getUserInfo() {
  try {
    const raw = session().getItem(USER_KEY)
    if (!raw) return {}
    const parsed = JSON.parse(raw)
    if (!parsed || typeof parsed !== 'object') return {}
    if (!Array.isArray(parsed.permissions)) {
      parsed.permissions = []
    }
    return parsed
  } catch {
    clearSession()
    return {}
  }
}

/** 登录成功后写入 token 与用户信息。 */
export function saveSession(token, userInfo) {
  try {
    session().setItem(TOKEN_KEY, token)
    session().setItem(USER_KEY, JSON.stringify(userInfo))
  } catch {
    // 存储不可用时静默失败（页面仍可继续使用，只是无法保持会话）
  }
}

/** 仅更新用户信息（保留 token）。 */
export function saveUserInfo(userInfo) {
  try {
    session().setItem(USER_KEY, JSON.stringify(userInfo))
  } catch {
    // 同上
  }
}

/** 清空当前标签页登录态。 */
export function clearSession() {
  try {
    session().removeItem(TOKEN_KEY)
    session().removeItem(USER_KEY)
  } catch {
    // 同上
  }
}

/**
 * 一次性清理旧版本写在 localStorage 里的登录态，
 * 避免升级后残留的管理员会话继续干扰。
 */
export function clearLegacySession() {
  try {
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
  } catch {
    // 同上
  }
}
