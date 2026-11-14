<script setup>
import { computed, ref, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '../../stores/user'
import { useEmployeeStore } from '../../stores/employee'
import WelcomeBanner from '../../components/WelcomeBanner.vue'
import { IMAGES } from '../../constants/images'

const quickEntries = [
  { title: '员工管理', path: '/admin/employee-manage', image: IMAGES.quickEntry.employee },
  { title: '部门管理', path: '/admin/department-manage', image: IMAGES.quickEntry.department },
  { title: '考勤管理', path: '/admin/attendance-manage', image: IMAGES.quickEntry.attendance },
  { title: '请假管理', path: '/admin/leave-manage', image: IMAGES.quickEntry.leave },
  { title: '工资管理', path: '/admin/salary-manage', image: IMAGES.quickEntry.salary },
  { title: '公告管理', path: '/admin/notice-manage', image: IMAGES.quickEntry.notice },
  { title: '工作日志', path: '/admin/work-log-manage', image: IMAGES.empty.log },
  { title: '报销管理', path: '/admin/reimbursement-manage', image: IMAGES.empty.reimbursement }
]

const router = useRouter()
const userStore = useUserStore()
const employeeStore = useEmployeeStore()

// 当前时间
const currentDate = ref('')
const currentTime = ref('')
let timer = null

// 统计数据
const stats = computed(() => {
  return {
    totalEmployees: employeeStore.employees.length,
    departments: employeeStore.departments.length,
    pendingLeaves: employeeStore.leaveRecords.filter(r => r.status === '待审批').length,
    pendingExpenses: employeeStore.reimbursementRecords.filter(r => r.status === '待审批').length,
    totalAttendance: employeeStore.attendanceRecords.length,
    totalAnnouncements: employeeStore.announcements.length
  }
})

// 部门人数统计
const departmentStats = computed(() => {
  return employeeStore.departments.map(dept => ({
    name: dept.name,
    count: dept.memberCount
  }))
})

const updateTime = () => {
  const now = new Date()
  const year = now.getFullYear()
  const month = now.getMonth() + 1
  const day = now.getDate()
  const hours = now.getHours().toString().padStart(2, '0')
  const minutes = now.getMinutes().toString().padStart(2, '0')
  const seconds = now.getSeconds().toString().padStart(2, '0')

  const weekDays = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六']
  const weekDay = weekDays[now.getDay()]

  currentDate.value = `${year}年${month}月${day}日 ${weekDay}`
  currentTime.value = `${hours}:${minutes}:${seconds}`
}

onMounted(async () => {
  updateTime()
  timer = setInterval(updateTime, 1000)
  await employeeStore.fetchEmployees()
  await Promise.all([
    employeeStore.fetchDepartments(),
    employeeStore.fetchLeaveRecords(),
    employeeStore.fetchAttendance(),
    employeeStore.fetchAnnouncements(),
    employeeStore.fetchReimbursementRecords()
  ])
})

onUnmounted(() => {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
})

const navigateTo = (path) => {
  router.push(path)
}
</script>

<template>
  <div class="admin-dashboard">
    <WelcomeBanner :image="IMAGES.welcome.admin">
      <div>
        <h2 style="font-size: 22px; margin-bottom: 8px;">
          欢迎回来，{{ userStore.userName }}！
        </h2>
        <p style="font-size: 14px;">
          {{ currentDate }} | {{ currentTime }}
        </p>
      </div>
      <img class="welcome-banner-thumb" :src="IMAGES.dashboard.analytics" alt="" />
    </WelcomeBanner>

    <!-- 统计卡片 -->
    <el-row :gutter="20" style="margin-bottom: 20px;">
      <el-col :span="4">
        <div class="stat-card" @click="navigateTo('/admin/employee-manage')" style="cursor: pointer;">
          <div class="stat-value">{{ stats.totalEmployees }}</div>
          <div class="stat-label">员工总数</div>
        </div>
      </el-col>
      <el-col :span="4">
        <div class="stat-card" style="background: linear-gradient(135deg, #38a169, #48bb78); cursor: pointer;" @click="navigateTo('/admin/department-manage')">
          <div class="stat-value">{{ stats.departments }}</div>
          <div class="stat-label">部门数量</div>
        </div>
      </el-col>
      <el-col :span="4">
        <div class="stat-card" style="background: linear-gradient(135deg, #d69e2e, #ecc94b); cursor: pointer;" @click="navigateTo('/admin/leave-manage')">
          <div class="stat-value">{{ stats.pendingLeaves }}</div>
          <div class="stat-label">待审批请假</div>
        </div>
      </el-col>
      <el-col :span="4">
        <div class="stat-card" style="background: linear-gradient(135deg, #e53e3e, #fc8181); cursor: pointer;" @click="navigateTo('/admin/reimbursement-manage')">
          <div class="stat-value">{{ stats.pendingExpenses }}</div>
          <div class="stat-label">待审批报销</div>
        </div>
      </el-col>
      <el-col :span="4">
        <div class="stat-card" style="background: linear-gradient(135deg, #805ad5, #9f7aea); cursor: pointer;" @click="navigateTo('/admin/attendance-manage')">
          <div class="stat-value">{{ stats.totalAttendance }}</div>
          <div class="stat-label">考勤记录</div>
        </div>
      </el-col>
      <el-col :span="4">
        <div class="stat-card" style="background: linear-gradient(135deg, #319795, #38b2ac); cursor: pointer;" @click="navigateTo('/admin/notice-manage')">
          <div class="stat-value">{{ stats.totalAnnouncements }}</div>
          <div class="stat-label">公告数量</div>
        </div>
      </el-col>
    </el-row>

    <div class="page-card dept-panel">
      <div class="page-header">
        <span class="page-title">部门人员统计</span>
      </div>
      <div class="dept-chart">
        <div
          v-for="dept in departmentStats"
          :key="dept.name"
          class="dept-bar-item"
        >
          <div class="dept-label">{{ dept.name }}</div>
          <div class="dept-bar-container">
            <div
              class="dept-bar"
              :style="{ width: Math.max(dept.count * 20, 8) + '%' }"
            ></div>
          </div>
          <div class="dept-count">{{ dept.count }}人</div>
        </div>
      </div>
    </div>

    <!-- 快捷入口 -->
    <div class="page-card" style="margin-top: 20px;">
      <div class="page-header">
        <span class="page-title">快捷入口</span>
      </div>
      <el-row :gutter="20">
        <el-col :span="3" v-for="item in quickEntries" :key="item.path">
          <div class="quick-entry-card" @click="navigateTo(item.path)">
            <img :src="item.image" :alt="item.title" />
            <span>{{ item.title }}</span>
          </div>
        </el-col>
      </el-row>
    </div>
  </div>
</template>

<style scoped>
.admin-dashboard {
  padding: 0;
}

.dept-chart {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.dept-bar-item {
  display: flex;
  align-items: center;
  gap: 12px;
}

.dept-label {
  width: 100px;
  font-size: 13px;
  color: #4a5568;
  text-align: right;
}

.dept-bar-container {
  flex: 1;
  height: 20px;
  background: #edf2f7;
  border-radius: 10px;
  overflow: hidden;
}

.dept-bar {
  height: 100%;
  background: linear-gradient(90deg, #1e3a5f, #3182ce);
  border-radius: 10px;
  transition: width 1s ease;
}

.dept-count {
  width: 45px;
  font-size: 13px;
  font-weight: 600;
  color: #1e3a5f;
}

.dept-panel {
  margin-bottom: 20px;
}

</style>
