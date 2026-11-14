<script setup>
import { ref, computed, onMounted } from 'vue'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import UserAvatar from '../../components/UserAvatar.vue'
import PageBanner from '../../components/PageBanner.vue'
import { IMAGES } from '../../constants/images'

const employeeStore = useEmployeeStore()

const searchKeyword = ref('')
const filterEmployee = ref('')
const filterDepartment = ref('')

onMounted(async () => {
  await Promise.all([
    employeeStore.fetchEmployees(),
    employeeStore.fetchDepartments(),
    employeeStore.fetchWorkLogs()
  ])
})

const workLogStats = computed(() => {
  const logs = allWorkLogs.value
  const today = new Date().toISOString().substring(0, 10)
  return {
    total: logs.length,
    today: logs.filter(l => l.date === today).length,
    employees: new Set(logs.map(l => l.employeeId)).size
  }
})

const allWorkLogs = computed(() => {
  let logs = employeeStore.workLogs.map(log => {
    const emp = employeeStore.getEmployeeInfo(log.employeeId)
    return {
      ...log,
      employeeName: emp?.name || employeeStore.getEmployeeName(log.employeeId) || '未知',
      employeeAvatar: emp?.avatar || '',
      department: emp?.department || '未分配',
      position: emp?.position || ''
    }
  })

  logs.sort((a, b) => new Date(b.date) - new Date(a.date))

  if (filterDepartment.value) {
    logs = logs.filter(l => l.department === filterDepartment.value)
  }

  if (filterEmployee.value) {
    logs = logs.filter(l => String(l.employeeId) === String(filterEmployee.value))
  }

  if (searchKeyword.value) {
    logs = logs.filter(l =>
      l.content.includes(searchKeyword.value) ||
      l.employeeName.includes(searchKeyword.value)
    )
  }

  return logs
})

const handleDelete = async (log) => {
  try {
    await ElMessageBox.confirm(`确定要删除 ${log.employeeName} 的工作日志吗？`, '警告', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await employeeStore.deleteWorkLog(log.id)
    await employeeStore.fetchWorkLogs()
    ElMessage.success('工作日志已删除')
  } catch {
    // 取消或失败
  }
}
</script>

<template>
  <div class="work-log-manage">
    <el-row :gutter="20" style="margin-bottom: 20px;">
      <el-col :span="8">
        <div class="stat-card">
          <div class="stat-value">{{ workLogStats.total }}</div>
          <div class="stat-label">日志总数</div>
        </div>
      </el-col>
      <el-col :span="8">
        <div class="stat-card" style="background: linear-gradient(135deg, #38a169, #48bb78);">
          <div class="stat-value">{{ workLogStats.today }}</div>
          <div class="stat-label">今日提交</div>
        </div>
      </el-col>
      <el-col :span="8">
        <div class="stat-card" style="background: linear-gradient(135deg, #805ad5, #9f7aea);">
          <div class="stat-value">{{ workLogStats.employees }}</div>
          <div class="stat-label">提交人数</div>
        </div>
      </el-col>
    </el-row>

    <PageBanner title="工作日志" :image="IMAGES.empty.log" />

    <div class="page-card">
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-select
            v-model="filterDepartment"
            placeholder="所属部门"
            clearable
            style="width: 140px;"
          >
            <el-option
              v-for="dept in employeeStore.departments"
              :key="dept.id"
              :label="dept.name"
              :value="dept.name"
            />
          </el-select>
          <el-select
            v-model="filterEmployee"
            placeholder="选择员工"
            clearable
            filterable
            style="width: 140px;"
          >
            <el-option
              v-for="emp in employeeStore.employees"
              :key="emp.id"
              :label="emp.name"
              :value="emp.id"
            />
          </el-select>
          <el-input
            v-model="searchKeyword"
            placeholder="搜索员工或工作内容"
            clearable
            style="width: 240px;"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
        </div>
      </div>

      <div v-if="allWorkLogs.length > 0" class="log-timeline">
        <div v-for="log in allWorkLogs" :key="log.id" class="log-entry">
          <div class="log-avatar">
            <UserAvatar :name="log.employeeName" :src="log.employeeAvatar" :size="44" />
          </div>
          <div class="log-body">
            <div class="log-header">
              <span class="log-author">{{ log.employeeName }}</span>
              <span class="log-position">{{ log.department }}</span>
              <span v-if="log.position" class="log-position">{{ log.position }}</span>
              <span class="log-date">{{ log.date }}</span>
            </div>
            <div class="log-content">{{ log.content }}</div>
            <div class="log-footer">
              <el-tag size="small" type="success">{{ log.status }}</el-tag>
              <el-button type="danger" link size="small" @click="handleDelete(log)">删除</el-button>
            </div>
          </div>
        </div>
      </div>

      <el-empty v-else description="暂无工作日志" />
    </div>
  </div>
</template>

<style scoped>
.log-timeline {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.log-entry {
  display: flex;
  gap: 16px;
  padding: 16px;
  background: #f8fafc;
  border-radius: 10px;
  transition: background 0.3s;
}

.log-entry:hover {
  background: #edf2f7;
}

.log-avatar {
  flex-shrink: 0;
}

.log-body {
  flex: 1;
}

.log-header {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
  flex-wrap: wrap;
}

.log-author {
  font-weight: 600;
  color: #1a2736;
  font-size: 15px;
}

.log-position {
  font-size: 12px;
  color: #718096;
  background: #e2e8f0;
  padding: 2px 8px;
  border-radius: 4px;
}

.log-date {
  font-size: 12px;
  color: #a0aec0;
  margin-left: auto;
}

.log-content {
  color: #4a5568;
  line-height: 1.6;
  font-size: 14px;
  margin-bottom: 10px;
  white-space: pre-wrap;
}

.log-footer {
  display: flex;
  align-items: center;
  gap: 12px;
}
</style>
