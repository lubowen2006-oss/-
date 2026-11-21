<script setup>
import { ref, computed, onMounted, watch } from 'vue'
import { useUserStore } from '../../stores/user'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage } from 'element-plus'
import { ATTENDANCE_RULES, ATTENDANCE_RULE_TEXT } from '../../utils/date'

const userStore = useUserStore()
const employeeStore = useEmployeeStore()

const now = new Date()
const selectedMonth = ref(`${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`)
const months = Array.from({ length: 6 }, (_, i) => {
  const d = new Date(now.getFullYear(), now.getMonth() - i, 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
})
const loading = ref(false)

const attendanceRecords = computed(() => {
  const empId = userStore.userId
  const month = selectedMonth.value
  void employeeStore.attendanceRecords
  if (!empId) return []
  return employeeStore.getAttendanceRecords(empId, month)
})

const todayRecord = computed(() => {
  const empId = userStore.userId
  if (!empId) return null
  const now = new Date()
  const todayStr = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
  return employeeStore.attendanceRecords.find(
    r => String(r.employeeId) === String(empId) && r.date === todayStr
  ) || null
})

const hasClockedInToday = computed(() => {
  return todayRecord.value && todayRecord.value.clockIn && todayRecord.value.clockIn !== '--'
})

const hasClockedOutToday = computed(() => {
  return todayRecord.value && todayRecord.value.clockOut && todayRecord.value.clockOut !== '--'
})

const monthlyStats = computed(() => {
  const records = attendanceRecords.value
  const total = records.length
  const normal = records.filter(r => r.status === '正常').length
  const late = records.filter(r => r.status === '迟到' || r.status === '迟到/早退').length
  const totalHours = records.reduce((sum, r) => sum + (Number(r.workHours) || 0), 0)
  const avgHours = total > 0 ? (totalHours / total).toFixed(1) : '0.0'

  return { total, normal, late, avgHours }
})

async function loadAttendance() {
  if (!userStore.userId) return
  // 拉取该员工全部考勤，月份筛选在前端完成，避免切换月份后找不到今日记录
  await employeeStore.fetchAttendance(userStore.userId)
}

onMounted(loadAttendance)

watch(() => userStore.userId, loadAttendance)
watch(selectedMonth, loadAttendance)

const handleClockIn = async () => {
  loading.value = true
  try {
    await employeeStore.clockIn(userStore.userId)
    await loadAttendance()
    ElMessage.success('签到成功')
  } catch (e) {
    ElMessage.error('签到失败：' + (e.message || '网络错误'))
  } finally {
    loading.value = false
  }
}

const handleClockOut = async () => {
  if (!todayRecord.value) return
  loading.value = true
  try {
    await employeeStore.clockOut(todayRecord.value.id, userStore.userId)
    await loadAttendance()
    ElMessage.success('签退成功')
  } catch (e) {
    ElMessage.error('签退失败：' + (e.message || '网络错误'))
  } finally {
    loading.value = false
  }
}

const getStatusType = (status) => {
  if (status === '正常') return 'success'
  if (status === '缺勤') return 'danger'
  return 'warning'
}

const getWeekday = (date) => {
  if (!date) return '—'
  const weekday = new Date(`${date}T12:00:00`).getDay()
  return ['日', '一', '二', '三', '四', '五', '六'][weekday] ?? '—'
}
</script>

<template>
  <div class="attendance">
    <!-- 统计卡片 -->
    <el-row :gutter="20" style="margin-bottom: 20px;">
      <el-col :span="6">
        <div class="stat-card tone-teal">
          <div class="stat-value">{{ monthlyStats.total }}</div>
          <div class="stat-label">出勤天数</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card tone-green">
          <div class="stat-value">{{ monthlyStats.normal }}</div>
          <div class="stat-label">正常出勤</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card tone-amber">
          <div class="stat-value">{{ monthlyStats.late }}</div>
          <div class="stat-label">迟到次数</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card tone-violet">
          <div class="stat-value">{{ monthlyStats.avgHours }}</div>
          <div class="stat-label">平均工时(小时)</div>
        </div>
      </el-col>
    </el-row>

    <div class="page-card">
      <div class="page-header">
        <span class="page-title">考勤记录</span>
        <div class="header-actions">
          <el-button
            type="success"
            :disabled="hasClockedInToday"
            :loading="loading"
            @click="handleClockIn"
          >
            <el-icon><Clock /></el-icon> 签到
          </el-button>
          <el-button
            type="warning"
            :disabled="!hasClockedInToday || hasClockedOutToday"
            :loading="loading"
            @click="handleClockOut"
          >
            <el-icon><SwitchButton /></el-icon> 签退
          </el-button>
          <el-select v-model="selectedMonth" placeholder="选择月份" style="width: 150px;">
            <el-option
              v-for="month in months"
              :key="month"
              :label="month"
              :value="month"
            />
          </el-select>
        </div>
      </div>

      <div class="attendance-rules">
        <el-icon class="rules-icon"><InfoFilled /></el-icon>
        <div class="rules-content">
          <span class="rules-title">考勤规则</span>
          <span class="rules-text">{{ ATTENDANCE_RULE_TEXT }}</span>
        </div>
      </div>

      <el-table
        :data="attendanceRecords"
        stripe
        style="width: 100%"
      >
        <el-table-column prop="date" label="日期" width="140" />
        <el-table-column label="星期" width="100">
          <template #default="{ row }">
            {{ getWeekday(row.date) }}
          </template>
        </el-table-column>
        <el-table-column prop="clockIn" label="上班打卡" width="120" align="center">
          <template #default="{ row }">
            <span :class="{ 'text-danger': row.clockIn > ATTENDANCE_RULES.workStart }">
              {{ row.clockIn }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="clockOut" label="下班打卡" width="120" align="center" />
        <el-table-column prop="workHours" label="工时(小时)" width="120" align="center" />
        <el-table-column prop="status" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)" size="small">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>

      <el-empty
        v-if="attendanceRecords.length === 0"
        :image-size="0"
        description="暂无考勤记录"
      />
    </div>
  </div>
</template>

<style scoped>
.header-actions {
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;
}

.attendance-rules {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin-bottom: 16px;
  padding: 12px 14px;
  background: #f0f9ff;
  border: 1px solid #bee3f8;
  border-radius: 8px;
  color: #2c5282;
}

.rules-icon {
  font-size: 18px;
  margin-top: 2px;
  color: #3182ce;
  flex-shrink: 0;
}

.rules-content {
  display: flex;
  flex-direction: column;
  gap: 4px;
  line-height: 1.5;
}

.rules-title {
  font-weight: 600;
  font-size: 14px;
}

.rules-text {
  font-size: 13px;
  color: #4a5568;
}

.text-danger {
  color: #e53e3e;
  font-weight: 600;
}
</style>
