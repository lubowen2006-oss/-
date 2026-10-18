import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import request from '../api/request'
import { useEmployeeStore } from './employee'

function loadStoredUserInfo() {
  try {
    const raw = localStorage.getItem('userInfo')
    if (!raw) return {}
    const parsed = JSON.parse(raw)
    if (!parsed || typeof parsed !== 'object') return {}
    // 兼容 WO-10B 之前的旧缓存：没有 permissions 视为空数组
    if (!Array.isArray(parsed.permissions)) {
      parsed.permissions = []
    }
    return parsed
  } catch {
    localStorage.removeItem('userInfo')
    return {}
  }
}

export const useUserStore = defineStore('user', () => {
  // 用户信息
  const userInfo = ref(loadStoredUserInfo())
  const token = ref(localStorage.getItem('token') || '')

  // 计算属性
  const isLoggedIn = computed(() => !!token.value)
  const currentUser = computed(() => userInfo.value)
  const userRole = computed(() => userInfo.value?.role || '')
  const userName = computed(() => userInfo.value?.realName || userInfo.value?.name || '')
  const userAvatar = computed(() => userInfo.value?.avatar || '')
  const userId = computed(() => userInfo.value?.id || null)
  const userDepartmentId = computed(() => userInfo.value?.departmentId || null)
  // WO-10B：登录接口返回的权限码，供菜单/路由/审批中心使用
  const permissions = computed(() => userInfo.value?.permissions || [])
  const hasPermission = (code) => permissions.value.includes(code)

  // API登录
  async function login(username, password, role) {
    try {
      const res = await request.post('/user/login', { username, password, role })
      if (res.code === 200) {
        const { token: authToken, user, permissions: userPermissions = [] } = res.data
        token.value = authToken
        userInfo.value = { ...user, permissions: Array.isArray(userPermissions) ? userPermissions : [] }
        localStorage.setItem('token', authToken)
        localStorage.setItem('userInfo', JSON.stringify(userInfo.value))
        return { success: true, user: userInfo.value }
      }
      throw new Error(res.message || '登录失败')
    } catch (err) {
      throw err
    }
  }

  // 登出
  function logout() {
    token.value = ''
    userInfo.value = {}
    localStorage.removeItem('token')
    localStorage.removeItem('userInfo')
    try {
      useEmployeeStore().reset()
    } catch {
      // Pinia 未初始化时忽略
    }
  }

  // 更新用户信息（保留 permissions，避免资料更新后权限丢失）
  function updateUserInfo(newInfo) {
    const merged = { ...userInfo.value, ...newInfo }
    if (!Array.isArray(merged.permissions)) {
      merged.permissions = Array.isArray(userInfo.value?.permissions) ? userInfo.value.permissions : []
    }
    userInfo.value = merged
    localStorage.setItem('userInfo', JSON.stringify(userInfo.value))
  }

  // API注册
  async function apiRegister(data) {
    try {
      const res = await request.post('/user/register', data)
      return { success: true, message: res.message }
    } catch (err) {
      return { success: false, message: err.message || '注册失败' }
    }
  }

  // 获取用户列表
  async function fetchUsers(params = {}) {
    try {
      const res = await request.get('/user/list', { params })
      return { success: true, data: res.data }
    } catch (err) {
      return { success: false, message: err.message || '获取用户列表失败' }
    }
  }

  // 更新用户
  async function updateUser(data) {
    try {
      const res = await request.put('/user/update', data)
      return { success: true, message: res.message }
    } catch (err) {
      return { success: false, message: err.message || '更新用户失败' }
    }
  }

  // 删除用户
  async function deleteUser(id) {
    try {
      const res = await request.delete(`/user/delete/${id}`)
      return { success: true, message: res.message }
    } catch (err) {
      return { success: false, message: err.message || '删除用户失败' }
    }
  }

  return {
    userInfo,
    token,
    isLoggedIn,
    currentUser,
    userRole,
    userName,
    userAvatar,
    userId,
    userDepartmentId,
    permissions,
    hasPermission,
    login,
    logout,
    updateUserInfo,
    apiRegister,
    fetchUsers,
    updateUser,
    deleteUser
  }
})
