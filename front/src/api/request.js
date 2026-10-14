import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '../router'

/** 避免多个 401 并发触发重复跳转 */
let handlingUnauthorized = false

function clearAuthSession() {
  localStorage.removeItem('token')
  localStorage.removeItem('userInfo')
  import('../stores/user').then(({ useUserStore }) => {
    useUserStore().logout()
  })
}

// 创建 axios 实例
const request = axios.create({
  baseURL: '/api',
  timeout: 15000,
  headers: {
    'Content-Type': 'application/json'
  }
})

// 请求拦截器
request.interceptors.request.use(
  config => {
    const token = localStorage.getItem('token')
    if (token) {
      config.headers['Authorization'] = `Bearer ${token}`
    }
    return config
  },
  error => {
    console.error('请求错误:', error)
    return Promise.reject(error)
  }
)

// 响应拦截器
request.interceptors.response.use(
  response => {
    const res = response.data
    if (res.code === 200 || res.code === 0) {
      return res
    } else {
      ElMessage.error(res.message || '请求失败')
      return Promise.reject(new Error(res.message || '请求失败'))
    }
  },
  error => {
    console.error('响应错误:', error)
    if (error.response) {
      switch (error.response.status) {
        case 401:
          if (handlingUnauthorized) break
          handlingUnauthorized = true
          ElMessage.error('登录已过期，请重新登录')
          clearAuthSession()
          if (router.currentRoute.value.path !== '/login') {
            router.replace('/login').finally(() => {
              handlingUnauthorized = false
            })
          } else {
            handlingUnauthorized = false
          }
          break
        case 403:
          ElMessage.error('没有权限访问')
          break
        case 404:
          ElMessage.error('请求的资源不存在')
          break
        case 500:
          ElMessage.error('服务器内部错误')
          break
        default:
          ElMessage.error(error.response.data?.message || '请求失败')
      }
    } else {
      ElMessage.error('网络连接失败，请检查网络')
    }
    return Promise.reject(error)
  }
)

export default request
