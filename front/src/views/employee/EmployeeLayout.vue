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

const baseMenuGroups = [
  {
    title: '工作台',
    items: [
      { path: '/employee/dashboard', title: '控制台', icon: 'Odometer' }
    ]
  },
  {
    title: '个人中心',
    items: [
      { path: '/employee/my-info', title: '个人信息', icon: 'User' },
      { path: '/employee/announcements', title: '公告通知', icon: 'Bell' }
    ]
  },
  {
    title: '人事事务',
    items: [
      { path: '/employee/leave-request', title: '请假申请', icon: 'Calendar' },
      { path: '/employee/attendance', title: '考勤记录', icon: 'Clock' },
      { path: '/employee/salary', title: '工资条', icon: 'Wallet' }
    ]
  },
  {
    title: '日常办公',
    items: [
      { path: '/employee/work-log', title: '工作日志', icon: 'Document' },
      { path: '/employee/reimbursement', title: '报销申请', icon: 'Money' }
    ]
  }
]

// 有 approval:act 才显示审批分组（普通员工看不到）
const menuGroups = computed(() => {
  const groups = baseMenuGroups.map(group => ({ ...group, items: [...group.items] }))
  if (canApprove.value) {
    groups.push({
      title: '审批',
      items: [
        { path: '/employee/approvals', title: '审批中心', icon: 'Stamp', badge: true }
      ]
    })
  }
  return groups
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
    // 取消
  }
}

const handleCommand = (command) => {
  if (command === 'profile') {
    router.push('/employee/my-info')
  } else if (command === 'logout') {
    handleLogout()
  }
}

const toggleSidebar = () => {
  isCollapsed.value = !isCollapsed.value
}
</script>

<template>
  <div class="layout-container employee-theme">
    <aside class="sidebar emp-sidebar" :class="{ collapsed: isCollapsed }">
      <div class="sidebar-accent" />
      <div class="sidebar-header">
        <img :src="IMAGES.logo" alt="" class="sidebar-logo" />
        <div v-show="!isCollapsed" class="sidebar-brand">
          <h2>{{ APP_NAME.employee }}</h2>
          <span>员工服务中心</span>
        </div>
      </div>

      <nav class="sidebar-nav">
        <div v-for="group in menuGroups" :key="group.title" class="nav-group">
          <div v-show="!isCollapsed" class="nav-group-title">{{ group.title }}</div>
          <router-link
            v-for="item in group.items"
            :key="item.path"
            :to="item.path"
            class="nav-item"
            :class="{ active: activeMenu === item.path }"
          >
            <el-icon><component :is="item.icon" /></el-icon>
            <span v-show="!isCollapsed">{{ item.title }}</span>
            <el-badge
              v-if="item.badge && approvalStore.pending > 0"
              :value="approvalStore.pending"
              :max="99"
              class="nav-badge"
            />
          </router-link>
        </div>
      </nav>

      <div class="sidebar-footer">
        <router-link
          to="/employee/enterprise-ai"
          class="nav-item ai-nav-item"
          :class="{ active: activeMenu === '/employee/enterprise-ai' }"
        >
          <el-icon><ChatDotRound /></el-icon>
          <span v-show="!isCollapsed">企业 AI</span>
        </router-link>
      </div>
    </aside>

    <div class="main-container">
      <header class="header emp-header">
        <div class="header-left">
          <button type="button" class="icon-btn" @click="toggleSidebar">
            <el-icon><Fold v-if="!isCollapsed" /><Expand v-else /></el-icon>
          </button>
          <div class="breadcrumb-wrap">
            <span class="crumb-root">{{ APP_NAME.employee }}</span>
            <span class="crumb-sep">/</span>
            <span class="crumb-current">{{ route.meta.title }}</span>
          </div>
        </div>

        <div class="header-right">
          <el-dropdown trigger="click" @command="handleCommand">
            <div class="user-chip">
              <UserAvatar :name="userStore.userName" :src="userStore.userAvatar" :size="38" />
              <div class="user-meta">
                <div class="user-name">{{ userStore.userName }}</div>
                <div class="user-role">{{ ROLE_LABEL.employee }}</div>
              </div>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">
                  <el-icon><User /></el-icon> 个人信息
                </el-dropdown-item>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon> 退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="content emp-content">
        <router-view />
      </main>
    </div>
  </div>
</template>

<style scoped>
.emp-sidebar {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #ffffff;
  border-right: 1px solid #e2e8f0;
  box-shadow: 4px 0 24px rgba(148, 163, 184, 0.06);
}

.sidebar-accent {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 4px;
  background: linear-gradient(180deg, #2dd4bf, #0d9488);
}

.sidebar-header {
  height: 72px;
  display: flex;
  align-items: center;
  padding: 0 18px 0 22px;
  gap: 12px;
  border-bottom: 1px solid #f1f5f9;
}

.sidebar-brand h2 {
  font-size: 14px;
  font-weight: 700;
  color: #0f172a;
  line-height: 1.3;
}

.sidebar-brand span {
  font-size: 11px;
  color: #94a3b8;
}

.sidebar-nav {
  flex: 1;
  overflow-y: auto;
  padding: 12px 10px 20px;
}

.nav-group {
  margin-bottom: 16px;
}

.nav-group-title {
  padding: 0 12px 8px;
  font-size: 11px;
  font-weight: 600;
  color: #94a3b8;
  letter-spacing: 0.06em;
}

.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  margin: 2px 0;
  border-radius: 12px;
  color: #64748b;
  text-decoration: none;
  font-size: 14px;
  transition: all 0.2s ease;
}

.nav-badge {
  margin-left: auto;
}

.emp-sidebar.collapsed .nav-badge {
  position: absolute;
  top: 2px;
  right: 2px;
  margin-left: 0;
}

.emp-sidebar.collapsed .nav-badge :deep(.el-badge__content) {
  transform: scale(0.8);
}

.nav-item:hover {
  background: #f0fdfa;
  color: #0d9488;
}

.nav-item.active {
  background: linear-gradient(135deg, rgba(13, 148, 136, 0.12), rgba(45, 212, 191, 0.16));
  color: #0f766e;
  font-weight: 600;
  box-shadow: inset 0 0 0 1px rgba(13, 148, 136, 0.12);
}

.sidebar-footer {
  padding: 12px 10px 16px;
  border-top: 1px solid #f1f5f9;
  flex-shrink: 0;
}

.ai-nav-item {
  background: linear-gradient(135deg, rgba(13, 148, 136, 0.06), rgba(45, 212, 191, 0.1));
  border: 1px dashed rgba(13, 148, 136, 0.25);
}

.ai-nav-item:hover,
.ai-nav-item.active {
  background: linear-gradient(135deg, rgba(13, 148, 136, 0.14), rgba(45, 212, 191, 0.2));
  border-style: solid;
}

.emp-sidebar.collapsed .nav-group-title {
  display: none;
}

.emp-sidebar.collapsed .nav-item {
  justify-content: center;
  padding: 12px;
}

.emp-sidebar.collapsed .sidebar-header {
  justify-content: center;
  padding: 0;
}

.emp-header {
  background: rgba(255, 255, 255, 0.88);
  backdrop-filter: blur(12px);
  border-bottom: 1px solid #e2e8f0;
  box-shadow: none;
}

.icon-btn {
  width: 36px;
  height: 36px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #fff;
  color: #64748b;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s ease;
}

.icon-btn:hover {
  color: #0d9488;
  border-color: #99f6e4;
  background: #f0fdfa;
}

.breadcrumb-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
}

.crumb-root {
  color: #94a3b8;
}

.crumb-sep {
  color: #cbd5e1;
}

.crumb-current {
  color: #0f172a;
  font-weight: 600;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 12px 6px 6px;
  border-radius: 999px;
  border: 1px solid #e2e8f0;
  background: #fff;
  cursor: pointer;
  transition: box-shadow 0.2s ease;
}

.user-chip:hover {
  box-shadow: 0 4px 14px rgba(148, 163, 184, 0.15);
}

.user-meta {
  line-height: 1.25;
}

.user-name {
  font-size: 13px;
  font-weight: 600;
  color: #0f172a;
}

.user-role {
  font-size: 11px;
  color: #0d9488;
}
</style>
