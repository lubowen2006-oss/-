import { createRouter, createWebHistory } from 'vue-router'
import { APP_NAME } from '../constants/brand'

// 路由配置
const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('../views/login/Login.vue'),
    meta: { title: '登录', requiresAuth: false }
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('../views/login/Register.vue'),
    meta: { title: '注册', requiresAuth: false }
  },
  {
    path: '/',
    redirect: '/login'
  },
  // 员工端路由
  {
    path: '/employee',
    component: () => import('../views/employee/EmployeeLayout.vue'),
    meta: { title: APP_NAME.employee, requiresAuth: true, role: 'employee' },
    children: [
      {
        path: '',
        redirect: '/employee/dashboard'
      },
      {
        path: 'dashboard',
        name: 'EmployeeDashboard',
        component: () => import('../views/employee/Dashboard.vue'),
        meta: { title: '控制台', icon: 'Odometer' }
      },
      {
        path: 'my-info',
        name: 'MyInfo',
        component: () => import('../views/employee/MyInfo.vue'),
        meta: { title: '个人信息', icon: 'User' }
      },
      {
        path: 'announcements',
        name: 'Announcements',
        component: () => import('../views/employee/Announcements.vue'),
        meta: { title: '公告通知', icon: 'Bell' }
      },
      {
        path: 'leave-request',
        name: 'LeaveRequest',
        component: () => import('../views/employee/LeaveRequest.vue'),
        meta: { title: '请假申请', icon: 'Calendar' }
      },
      {
        path: 'attendance',
        name: 'Attendance',
        component: () => import('../views/employee/Attendance.vue'),
        meta: { title: '考勤记录', icon: 'Clock' }
      },
      {
        path: 'salary',
        name: 'Salary',
        component: () => import('../views/employee/Salary.vue'),
        meta: { title: '工资条', icon: 'Wallet' }
      },
      {
        path: 'work-log',
        name: 'WorkLog',
        component: () => import('../views/employee/WorkLog.vue'),
        meta: { title: '工作日志', icon: 'Document' }
      },
      {
        path: 'reimbursement',
        name: 'Reimbursement',
        component: () => import('../views/employee/Reimbursement.vue'),
        meta: { title: '报销申请', icon: 'Money' }
      },
      {
        path: 'approvals',
        name: 'EmployeeApprovals',
        component: () => import('../views/shared/ApprovalCenter.vue'),
        meta: { title: '审批中心', icon: 'Stamp', permission: 'approval:act' }
      },
      {
        path: 'enterprise-ai',
        name: 'EmployeeEnterpriseAi',
        component: () => import('../views/shared/EnterpriseAi.vue'),
        meta: { title: '企业 AI', icon: 'ChatDotRound' }
      }
    ]
  },
  // 管理员端路由
  {
    path: '/admin',
    component: () => import('../views/admin/AdminLayout.vue'),
    meta: { title: APP_NAME.admin, requiresAuth: true, role: 'admin' },
    children: [
      {
        path: '',
        redirect: '/admin/dashboard'
      },
      {
        path: 'dashboard',
        name: 'AdminDashboard',
        component: () => import('../views/admin/AdminDashboard.vue'),
        meta: { title: '控制台', icon: 'Monitor' }
      },
      {
        path: 'employee-manage',
        name: 'EmployeeManage',
        component: () => import('../views/admin/EmployeeManage.vue'),
        meta: { title: '员工管理', icon: 'Avatar' }
      },
      {
        path: 'department-manage',
        name: 'DepartmentManage',
        component: () => import('../views/admin/DepartmentManage.vue'),
        meta: { title: '部门管理', icon: 'OfficeBuilding' }
      },
      {
        path: 'attendance-manage',
        name: 'AttendanceManage',
        component: () => import('../views/admin/AttendanceManage.vue'),
        meta: { title: '考勤管理', icon: 'Clock' }
      },
      {
        path: 'leave-manage',
        name: 'LeaveManage',
        component: () => import('../views/admin/LeaveManage.vue'),
        meta: { title: '请假管理', icon: 'Calendar' }
      },
      {
        path: 'approval-center',
        name: 'AdminApprovals',
        component: () => import('../views/shared/ApprovalCenter.vue'),
        meta: { title: '审批中心', icon: 'Stamp', permission: 'approval:act' }
      },
      {
        path: 'salary-manage',
        name: 'SalaryManage',
        component: () => import('../views/admin/SalaryManage.vue'),
        meta: { title: '工资管理', icon: 'Wallet' }
      },
      {
        path: 'notice-manage',
        name: 'NoticeManage',
        component: () => import('../views/admin/NoticeManage.vue'),
        meta: { title: '公告管理', icon: 'Bell' }
      },
      {
        path: 'work-log-manage',
        name: 'WorkLogManage',
        component: () => import('../views/admin/WorkLogManage.vue'),
        meta: { title: '工作日志', icon: 'Document' }
      },
      {
        path: 'reimbursement-manage',
        name: 'ReimbursementManage',
        component: () => import('../views/admin/ReimbursementManage.vue'),
        meta: { title: '报销管理', icon: 'Money' }
      },
      {
        path: 'enterprise-ai',
        name: 'AdminEnterpriseAi',
        component: () => import('../views/shared/EnterpriseAi.vue'),
        meta: { title: '企业 AI', icon: 'ChatDotRound' }
      }
    ]
  }
]

// 创建路由实例
const router = createRouter({
  history: createWebHistory(),
  routes
})

function getStoredUserInfo() {
  try {
    const raw = localStorage.getItem('userInfo')
    return raw ? JSON.parse(raw) : {}
  } catch {
    localStorage.removeItem('userInfo')
    localStorage.removeItem('token')
    return {}
  }
}

// 路由守卫
router.beforeEach((to, from, next) => {
  // 设置页面标题
  const appName = to.meta.role === 'admin' || to.path.startsWith('/admin')
    ? APP_NAME.admin
    : APP_NAME.employee
  document.title = `${to.meta.title || appName} - ${appName}`

  const token = localStorage.getItem('token')
  const userInfo = getStoredUserInfo()

  if (to.path === '/login' || to.path === '/register') {
    // 如果已登录，跳转到对应角色首页
    if (token && userInfo.role) {
      const role = userInfo.role
      if (role === 'admin') {
        next('/admin/dashboard')
      } else {
        next('/employee/dashboard')
      }
      return
    }
    next()
    return
  }

  // 检查是否需要登录
  if (to.meta.requiresAuth && !token) {
    next('/login')
    return
  }

  // 检查角色权限
  if (to.meta.role && userInfo.role !== to.meta.role) {
    if (!userInfo.role) {
      next('/login')
      return
    }
    if (userInfo.role === 'admin') {
      next('/admin/dashboard')
    } else {
      next('/employee/dashboard')
    }
    return
  }

  // WO-10B：检查路由级权限（如 approval:act）；旧缓存没有 permissions 时按无权限处理
  if (to.meta.permission) {
    const userPermissions = Array.isArray(userInfo.permissions) ? userInfo.permissions : []
    if (!userPermissions.includes(to.meta.permission)) {
      next(userInfo.role === 'admin' ? '/admin/dashboard' : '/employee/dashboard')
      return
    }
  }

  next()
})

export default router
