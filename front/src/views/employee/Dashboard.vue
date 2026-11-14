<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '../../stores/user'
import { useEmployeeStore } from '../../stores/employee'
import { IMAGES } from '../../constants/images'

const router = useRouter()
const userStore = useUserStore()
const employeeStore = useEmployeeStore()

const currentDate = ref('')
const currentTime = ref('')
let timer = null

const stats = computed(() => {
  const empId = userStore.userId
  if (!empId) return { normalDays: 0, leaveDays: 0, pendingLeaves: 0, workLogCount: 0 }
  const now = new Date()
  const currentMonth = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
  const attendance = employeeStore.getAttendanceRecords(empId, currentMonth)
  return {
    normalDays: attendance.filter(r => r.status === '正常').length,
    leaveDays: attendance.filter(r => r.status === '迟到' || r.status === '迟到/早退').length,
    pendingLeaves: employeeStore.getLeaveRecords(empId).filter(r => r.status === '待审批').length,
    workLogCount: employeeStore.getWorkLogs(empId).length
  }
})

const statCards = computed(() => [
  { key: 'normal', value: stats.value.normalDays, label: '本月正常出勤', icon: 'CircleCheck', tone: 'teal' },
  { key: 'late', value: stats.value.leaveDays, label: '本月迟到次数', icon: 'AlarmClock', tone: 'amber' },
  { key: 'log', value: stats.value.workLogCount, label: '已提交日志', icon: 'Document', tone: 'sky' },
  { key: 'pending', value: stats.value.pendingLeaves, label: '待审批申请', icon: 'Clock', tone: 'rose' }
])

const latestAnnouncements = computed(() => employeeStore.announcements.slice(0, 3))

const recentLogs = computed(() => {
  const empId = userStore.userId
  if (!empId) return []
  return employeeStore.getWorkLogs(empId).slice(-3).reverse()
})

const quickActions = [
  { title: '请假申请', desc: '提交休假', path: '/employee/leave-request', icon: 'Calendar', tone: 'mint' },
  { title: '工作日志', desc: '记录今日', path: '/employee/work-log', icon: 'EditPen', tone: 'sky' },
  { title: '考勤记录', desc: '查看打卡', path: '/employee/attendance', icon: 'Clock', tone: 'amber' },
  { title: '工资查询', desc: '薪资明细', path: '/employee/salary', icon: 'Wallet', tone: 'violet' }
]

const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 12) return '上午好'
  if (h < 18) return '下午好'
  return '晚上好'
})

const updateTime = () => {
  const now = new Date()
  const weekDays = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六']
  currentDate.value = `${now.getFullYear()}年${now.getMonth() + 1}月${now.getDate()}日 ${weekDays[now.getDay()]}`
  currentTime.value = [now.getHours(), now.getMinutes(), now.getSeconds()]
    .map(n => String(n).padStart(2, '0')).join(':')
}

onMounted(() => {
  employeeStore.fetchAttendance(userStore.userId)
  employeeStore.fetchLeaveRecords(userStore.userId)
  employeeStore.fetchWorkLogs(userStore.userId)
  employeeStore.fetchAnnouncements(1)
  updateTime()
  timer = setInterval(updateTime, 1000)
})

onUnmounted(() => {
  if (timer) clearInterval(timer)
})

const navigateTo = (path) => router.push(path)
</script>

<template>
  <div class="emp-dashboard">
    <section class="hero-panel">
      <div class="hero-copy">
        <span class="hero-badge">员工工作台</span>
        <h1>{{ greeting }}，{{ userStore.userName }}</h1>
        <p>{{ currentDate }} · 祝你今天工作顺利</p>
      </div>
      <div class="hero-clock">
        <span class="clock-label">当前时间</span>
        <strong>{{ currentTime }}</strong>
      </div>
      <img class="hero-illus" :src="IMAGES.dashboard.team" alt="" />
    </section>

    <section class="stat-bento">
      <article
        v-for="item in statCards"
        :key="item.key"
        class="stat-tile"
        :class="`stat-tile--${item.tone}`"
      >
        <div class="stat-tile-icon">
          <el-icon><component :is="item.icon" /></el-icon>
        </div>
        <div class="stat-tile-body">
          <strong>{{ item.value }}</strong>
          <span>{{ item.label }}</span>
        </div>
      </article>
    </section>

    <section class="content-bento">
      <article class="panel panel-actions">
        <header class="panel-head">
          <h3>快捷操作</h3>
          <span>常用功能一键直达</span>
        </header>
        <div class="action-grid">
          <button
            v-for="action in quickActions"
            :key="action.title"
            type="button"
            class="action-tile"
            :class="`action-tile--${action.tone}`"
            @click="navigateTo(action.path)"
          >
            <el-icon><component :is="action.icon" /></el-icon>
            <strong>{{ action.title }}</strong>
            <small>{{ action.desc }}</small>
          </button>
        </div>
      </article>

      <article class="panel panel-feed">
        <header class="panel-head">
          <div>
            <h3>最新公告</h3>
            <span>公司动态早知道</span>
          </div>
          <button type="button" class="text-link" @click="navigateTo('/employee/announcements')">查看全部</button>
        </header>
        <div v-if="latestAnnouncements.length" class="feed-list">
          <div v-for="item in latestAnnouncements" :key="item.id" class="feed-item">
            <el-tag :type="item.type === '重要' ? 'danger' : 'info'" size="small">{{ item.type }}</el-tag>
            <div class="feed-main">
              <p>{{ item.title }}</p>
              <time>{{ item.publishDate }}</time>
            </div>
          </div>
        </div>
        <div v-else class="feed-empty">暂无公告</div>
      </article>

      <article class="panel panel-feed">
        <header class="panel-head">
          <div>
            <h3>最近工作日志</h3>
            <span>回顾近期工作内容</span>
          </div>
          <button type="button" class="text-link" @click="navigateTo('/employee/work-log')">查看全部</button>
        </header>
        <div v-if="recentLogs.length" class="timeline">
          <div v-for="log in recentLogs" :key="log.id" class="timeline-item">
            <div class="timeline-dot" />
            <div class="timeline-body">
              <time>{{ log.date }}</time>
              <p>{{ log.content }}</p>
            </div>
          </div>
        </div>
        <div v-else class="feed-empty">暂无日志</div>
      </article>
    </section>
  </div>
</template>

<style scoped>
.emp-dashboard {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.hero-panel {
  position: relative;
  display: grid;
  grid-template-columns: 1fr auto auto;
  align-items: center;
  gap: 20px;
  padding: 28px 32px;
  border-radius: 20px;
  background: linear-gradient(120deg, #ffffff 0%, #f0fdfa 45%, #ecfeff 100%);
  border: 1px solid #ccfbf1;
  box-shadow: 0 12px 32px rgba(13, 148, 136, 0.08);
  overflow: hidden;
}

.hero-panel::before {
  content: '';
  position: absolute;
  top: -40px;
  right: 120px;
  width: 160px;
  height: 160px;
  border-radius: 50%;
  background: rgba(45, 212, 191, 0.18);
  filter: blur(8px);
}

.hero-badge {
  display: inline-block;
  padding: 4px 12px;
  margin-bottom: 10px;
  border-radius: 999px;
  background: rgba(13, 148, 136, 0.1);
  color: #0f766e;
  font-size: 12px;
  font-weight: 600;
}

.hero-copy h1 {
  font-family: 'Noto Serif SC', serif;
  font-size: 26px;
  color: #0f172a;
  margin-bottom: 6px;
}

.hero-copy p {
  color: #64748b;
  font-size: 14px;
}

.hero-clock {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  padding: 14px 18px;
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.85);
  border: 1px solid #e2e8f0;
  min-width: 140px;
}

.clock-label {
  font-size: 12px;
  color: #94a3b8;
  margin-bottom: 4px;
}

.hero-clock strong {
  font-size: 22px;
  font-variant-numeric: tabular-nums;
  color: #0d9488;
  letter-spacing: 0.04em;
}

.hero-illus {
  width: 120px;
  height: 80px;
  object-fit: cover;
  border-radius: 14px;
  border: 2px solid #fff;
  box-shadow: 0 8px 20px rgba(148, 163, 184, 0.2);
}

.stat-bento {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.stat-tile {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 18px 16px;
  border-radius: 16px;
  background: #fff;
  border: 1px solid #e2e8f0;
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.stat-tile:hover {
  transform: translateY(-3px);
  box-shadow: 0 10px 24px rgba(148, 163, 184, 0.15);
}

.stat-tile-icon {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.stat-tile--teal .stat-tile-icon { background: #ccfbf1; color: #0d9488; }
.stat-tile--amber .stat-tile-icon { background: #fef3c7; color: #d97706; }
.stat-tile--sky .stat-tile-icon { background: #e0f2fe; color: #0284c7; }
.stat-tile--rose .stat-tile-icon { background: #ffe4e6; color: #e11d48; }

.stat-tile-body strong {
  display: block;
  font-size: 26px;
  line-height: 1.1;
  color: #0f172a;
  margin-bottom: 4px;
}

.stat-tile-body span {
  font-size: 12px;
  color: #64748b;
}

.content-bento {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr;
  gap: 16px;
}

.panel {
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 18px;
  padding: 20px;
  box-shadow: 0 4px 16px rgba(148, 163, 184, 0.06);
}

.panel-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 16px;
}

.panel-head h3 {
  font-size: 16px;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 4px;
}

.panel-head span {
  font-size: 12px;
  color: #94a3b8;
}

.text-link {
  border: none;
  background: none;
  color: #0d9488;
  font-size: 13px;
  cursor: pointer;
  padding: 0;
  white-space: nowrap;
}

.action-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

.action-tile {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  padding: 14px;
  border: 1px solid #e2e8f0;
  border-radius: 14px;
  background: #f8fafc;
  cursor: pointer;
  transition: all 0.2s ease;
  text-align: left;
}

.action-tile .el-icon {
  font-size: 20px;
  margin-bottom: 4px;
}

.action-tile strong {
  font-size: 14px;
  color: #0f172a;
}

.action-tile small {
  font-size: 11px;
  color: #94a3b8;
}

.action-tile:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 18px rgba(148, 163, 184, 0.12);
}

.action-tile--mint { border-color: #99f6e4; background: #f0fdfa; }
.action-tile--mint .el-icon { color: #0d9488; }
.action-tile--sky { border-color: #bae6fd; background: #f0f9ff; }
.action-tile--sky .el-icon { color: #0284c7; }
.action-tile--amber { border-color: #fde68a; background: #fffbeb; }
.action-tile--amber .el-icon { color: #d97706; }
.action-tile--violet { border-color: #ddd6fe; background: #faf5ff; }
.action-tile--violet .el-icon { color: #7c3aed; }

.feed-list,
.timeline {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.feed-item {
  display: flex;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 12px;
  background: #f8fafc;
}

.feed-main p {
  font-size: 13px;
  color: #334155;
  margin-bottom: 4px;
  line-height: 1.4;
}

.feed-main time {
  font-size: 11px;
  color: #94a3b8;
}

.timeline-item {
  display: flex;
  gap: 12px;
  padding-left: 4px;
}

.timeline-dot {
  width: 10px;
  height: 10px;
  margin-top: 6px;
  border-radius: 50%;
  background: #2dd4bf;
  box-shadow: 0 0 0 4px rgba(45, 212, 191, 0.2);
  flex-shrink: 0;
}

.timeline-body time {
  display: block;
  font-size: 11px;
  color: #0d9488;
  margin-bottom: 4px;
}

.timeline-body p {
  font-size: 13px;
  color: #475569;
  line-height: 1.5;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.feed-empty {
  padding: 32px 0;
  text-align: center;
  color: #94a3b8;
  font-size: 13px;
}

@media (max-width: 1200px) {
  .stat-bento { grid-template-columns: repeat(2, 1fr); }
  .content-bento { grid-template-columns: 1fr; }
}

@media (max-width: 768px) {
  .hero-panel {
    grid-template-columns: 1fr;
  }
  .hero-illus { display: none; }
  .hero-clock { align-items: flex-start; }
}
</style>
