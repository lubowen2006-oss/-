<script setup>
import { ref, computed, onMounted, watch } from 'vue'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ATTENDANCE_RULES, ATTENDANCE_RULE_TEXT } from '../../utils/date'

const employeeStore = useEmployeeStore()

const now = new Date()
const selectedMonth = ref(`${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`)

async function loadAttendance() {
  await employeeStore.fetchAttendance(null, selectedMonth.value)
}

onMounted(async () => {
  await employeeStore.fetchEmployees()
  await loadAttendance()
})

watch(selectedMonth, loadAttendance)
const searchKeyword = ref('')
const filterStatus = ref('')
const deleteLoading = ref(false)

const months = Array.from({ length: 6 }, (_, i) => {
  const d = new Date(now.getFullYear(), now.getMonth() - i, 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
})

const attendanceRecords = computed(() => {
  let result = []

  employeeStore.employees.forEach(emp => {
    const records = employeeStore.getAttendanceRecords(emp.id, selectedMonth.value)
    records.forEach(record => {
      result.push({
        ...record,
        employeeName: emp.name,
        department: emp.department
      })
    })
  })

  if (searchKeyword.value) {
    result = result.filter(r =>
      r.employeeName.includes(searchKeyword.value) ||
      r.department.includes(searchKeyword.value)
    )
  }

  if (filterStatus.value) {
    result = result.filter(r => r.status === filterStatus.value)
  }

  return result
})

const monthlyStats = computed(() => {
  const records = attendanceRecords.value
  return {
    total: records.length,
    normal: records.filter(r => r.status === '正常').length,
    late: records.filter(r => r.status === '迟到' || r.status === '迟到/早退').length,
    rate: records.length > 0 ? ((records.filter(r => r.status === '正常').length / records.length) * 100).toFixed(1) : 0
  }
})

const getStatusType = (status) => {
  if (status === '正常') return 'success'
  if (status === '缺勤') return 'danger'
  return 'warning'
}

const handleDelete = async (row) => {
  try {
    await ElMessageBox.confirm(
      `确定要删除 ${row.employeeName} 在 ${row.date} 的考勤记录吗？`,
      '删除确认',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    deleteLoading.value = true
    await employeeStore.deleteAttendance(row.id, null, selectedMonth.value)
    ElMessage.success('删除成功')
  } catch (e) {
    if (e !== 'cancel' && e?.message !== 'cancel') {
      ElMessage.error('删除失败：' + (e.message || '网络错误'))
    }
  } finally {
    deleteLoading.value = false
  }
}
</script>

<template>
  <div class="attendance-manage">
    <!-- 统计卡片 -->
    <el-row :gutter="20" style="margin-bottom: 20px;">
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-value">{{ monthlyStats.total }}</div>
          <div class="stat-label">总打卡次数</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #38a169, #48bb78);">
          <div class="stat-value">{{ monthlyStats.normal }}</div>
          <div class="stat-label">正常打卡</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #d69e2e, #ecc94b);">
          <div class="stat-value">{{ monthlyStats.late }}</div>
          <div class="stat-label">迟到次数</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #3182ce, #4299e1);">
          <div class="stat-value">{{ monthlyStats.rate }}%</div>
          <div class="stat-label">出勤率</div>
        </div>
      </el-col>
    </el-row>

    <div class="page-card">
      <div class="page-header">
        <span class="page-title">考勤管理</span>
        <el-select v-model="selectedMonth" placeholder="选择月份" style="width: 150px;">
          <el-option
            v-for="month in months"
            :key="month"
            :label="month"
            :value="month"
          />
        </el-select>
      </div>

      <div class="attendance-rules">
        <el-icon class="rules-icon"><InfoFilled /></el-icon>
        <div class="rules-content">
          <span class="rules-title">考勤规则</span>
          <span class="rules-text">{{ ATTENDANCE_RULE_TEXT }}</span>
        </div>
      </div>

      <!-- 搜索和筛选 -->
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="searchKeyword"
            placeholder="搜索员工姓名或部门"
            clearable
            style="width: 250px;"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-select v-model="filterStatus" placeholder="打卡状态" clearable style="width: 130px;">
            <el-option label="正常" value="正常" />
            <el-option label="迟到" value="迟到" />
            <el-option label="早退" value="早退" />
            <el-option label="迟到/早退" value="迟到/早退" />
          </el-select>
        </div>
      </div>

      <!-- 考勤表格 -->
      <el-table
        :data="attendanceRecords"
        stripe
        style="width: 100%"
      >
        <el-table-column prop="employeeName" label="员工姓名" width="120" />
        <el-table-column prop="department" label="部门" width="130" />
        <el-table-column prop="date" label="日期" width="120" />
        <el-table-column label="星期" width="80" align="center">
          <template #default="{ row }">
            {{ ['日', '一', '二', '三', '四', '五', '六'][new Date(`${row.date}T12:00:00`).getDay()] }}
          </template>
        </el-table-column>
        <el-table-column prop="clockIn" label="上班打卡" width="100" align="center">
          <template #default="{ row }">
            <span :class="{ 'text-danger': row.clockIn > ATTENDANCE_RULES.workStart }">
              {{ row.clockIn }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="clockOut" label="下班打卡" width="100" align="center" />
        <el-table-column prop="workHours" label="工时" width="80" align="center" />
        <el-table-column prop="status" label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)" size="small">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" align="center" fixed="right">
          <template #default="{ row }">
            <el-button
              type="danger"
              size="small"
              link
              :loading="deleteLoading"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<style scoped>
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
