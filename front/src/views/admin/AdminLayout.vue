<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useUserStore } from '../../stores/user'
import { useApprovalStore } from '../../stores/approval'
import { ElMessageBox, ElMessage } from 'element-plus'
import UserAvatar from '../../components/UserAvatar.vue'
import { APP_NAME, ROLE_LABEL } from '../../constants/brand'
import { IMAGES } from '../../constants/images'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const approvalStore = useApprovalStore()

const isCollapsed = ref(false)
const canApprove = computed(() => userStore.hasPermission('approval:act'))

const baseMenuItems = [
  { path: '/admin/dashboard', title: '控制台', icon: 'Monitor' },
  { path: '/admin/employee-manage', title: '员工管理', icon: 'Avatar' },
  { path: '/admin/department-manage', title: '部门管理', icon: 'OfficeBuilding' },
  { path: '/admin/attendance-manage', title: '考勤管理', icon: 'Clock' },
  { path: '/admin/leave-manage', title: '请假管理', icon: 'Calendar' },
  { path: '/admin/salary-manage', title: '工资管理', icon: 'Wallet' },
  { path: '/admin/notice-manage', title: '公告管理', icon: 'Bell' },
  { path: '/admin/work-log-manage', title: '工作日志', icon: 'Document' },
  { path: '/admin/reimbursement-manage', title: '报销管理', icon: 'Money' },
  { path: '/admin/enterprise-ai', title: '企业 AI', icon: 'ChatDotRound' }
]

// 管理员有 approval:act 时在“请假管理”后插入审批中心
const menuItems = computed(() => {
  const items = [...baseMenuItems]
  if (canApprove.value) {
    const index = items.findIndex(item => item.path === '/admin/leave-manage')
    items.splice(index + 1, 0, {
      path: '/admin/approval-center',
      title: '审批中心',
      icon: 'Stamp',
      badge: true
    })
  }
  return items
})

onMounted(() => {
  if (canApprove.value) {
    approvalStore.fetchStats()
  }
})

const activeMenu = computed(() => route.path)

const handleLogout = async () => {
  try {
    await ElMessageBox.confirm('确定要退出登录吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    userStore.logout()
    approvalStore.reset()
    ElMessage.success('已退出登录')
    router.push('/login')
  } catch {
    // 取消操作
  }
}

const toggleSidebar = () => {
  isCollapsed.value = !isCollapsed.value
}
</script>

<template>
  <div class="layout-container">
    <div class="sidebar" :class="{ collapsed: isCollapsed }">
      <div class="sidebar-header">
        <img :src="IMAGES.logo" alt="" class="sidebar-logo" />
        <h2 v-show="!isCollapsed" style="font-size: 15px;">{{ APP_NAME.admin }}</h2>
      </div>

      <el-menu
        :default-active="activeMenu"
        :collapse="isCollapsed"
        router
        style="flex: 1; overflow-y: auto;"
      >
        <el-menu-item
          v-for="item in menuItems"
          :key="item.path"
          :index="item.path"
        >
          <el-icon><component :is="item.icon" /></el-icon>
          <template #title>
            <span>{{ item.title }}</span>
            <el-badge
              v-if="item.badge && approvalStore.pending > 0"
              :value="approvalStore.pending"
              :max="99"
              class="menu-badge"
            />
          </template>
        </el-menu-item>
      </el-menu>
    </div>

    <div class="main-container">
      <div class="header">
        <div class="header-left">
          <el-icon
            style="cursor: pointer; font-size: 20px;"
            @click="toggleSidebar"
          >
            <Fold v-if="!isCollapsed" />
            <Expand v-else />
          </el-icon>
          <el-breadcrumb separator="/">
            <el-breadcrumb-item :to="{ path: '/admin/dashboard' }">首页</el-breadcrumb-item>
            <el-breadcrumb-item>{{ route.meta.title }}</el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="header-right">
          <el-dropdown trigger="click" @command="(cmd) => cmd === 'logout' && handleLogout()">
            <div class="user-info">
              <UserAvatar :name="userStore.userName" :src="userStore.userAvatar" :size="36" />
              <div>
                <div class="user-name">{{ userStore.userName }}</div>
                <div class="user-role">{{ ROLE_LABEL.admin }}</div>
              </div>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon> 退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>

      <div class="content">
        <router-view />
      </div>
    </div>
  </div>
</template>

<style scoped>
.el-menu {
  border-right: none !important;
}

.el-menu:not(.el-menu--collapse) {
  width: 100%;
}

.menu-badge {
  margin-left: 10px;
}

.menu-badge :deep(.el-badge__content) {
  position: static;
  transform: none;
}
</style>
