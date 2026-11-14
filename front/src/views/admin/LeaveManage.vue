<script setup>
import { ref, computed, onMounted } from 'vue'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageBanner from '../../components/PageBanner.vue'
import { IMAGES } from '../../constants/images'
import AiAssistButton from '../../components/AiAssistButton.vue'
import ApprovalProgressDialog from '../../components/ApprovalProgressDialog.vue'

const employeeStore = useEmployeeStore()

onMounted(() => {
  employeeStore.fetchLeaveRecords()
  employeeStore.fetchEmployees()
})

const searchKeyword = ref('')
const filterStatus = ref('')
const filterType = ref('')

const leaveRecords = computed(() => {
  let result = employeeStore.getLeaveRecords()

  if (searchKeyword.value) {
    result = result.filter(r =>
      r.employeeName.includes(searchKeyword.value)
    )
  }

  if (filterStatus.value) {
    result = result.filter(r => r.status === filterStatus.value)
  }

  if (filterType.value) {
    result = result.filter(r => r.type === filterType.value)
  }

  return result
})

const leaveStats = computed(() => {
  const records = employeeStore.getLeaveRecords()
  return {
    total: records.length,
    pending: records.filter(r => r.status === '待审批').length,
    approved: records.filter(r => r.status === '已批准').length,
    rejected: records.filter(r => r.status === '已拒绝').length
  }
})

const showApproveDialog = ref(false)
const approvingRecord = ref(null)
const approvalApproved = ref(true)
const approvalComment = ref('')

const handleApprove = (record, approved) => {
  approvingRecord.value = record
  approvalApproved.value = approved
  approvalComment.value = ''
  showApproveDialog.value = true
}

const confirmApprove = async () => {
  if (!approvingRecord.value) return
  const action = approvalApproved.value ? '批准' : '拒绝'
  try {
    await employeeStore.approveLeave(
      approvingRecord.value.id,
      approvalApproved.value,
      approvalComment.value
    )
    ElMessage.success(`已${action}请假申请`)
    showApproveDialog.value = false
    approvingRecord.value = null
  } catch {
    // 失败由拦截器提示
  }
}

const handleDelete = async (record) => {
  try {
    await ElMessageBox.confirm(`确定要删除 ${record.employeeName} 的请假记录吗？删除后无法恢复。`, '警告', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await employeeStore.deleteLeave(record.id)
    ElMessage.success('已删除请假记录')
  } catch {
    // 取消或失败
  }
}

const getStatusType = (status) => {
  const map = {
    '已批准': 'success',
    '已拒绝': 'danger',
    '已撤销': 'info',
    '待审批': 'warning'
  }
  return map[status] || 'info'
}

// WO-10B：审批进度弹窗
const showProgress = ref(false)
const progressId = ref(null)

const openProgress = (row) => {
  progressId.value = row.id
  showProgress.value = true
}

// 多级审批兜底提示
const fallbackHint = (record) => {
  if (!record || Number(record.approvalTotal) <= 1) return ''
  return `该申请有 ${record.approvalTotal} 级审批，管理员操作将跳过剩余节点（兜底终审）。`
}
</script>

<template>
  <div class="leave-manage">
    <!-- 统计卡片 -->
    <el-row :gutter="20" style="margin-bottom: 20px;">
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-value">{{ leaveStats.total }}</div>
          <div class="stat-label">请假总数</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #d69e2e, #ecc94b);">
          <div class="stat-value">{{ leaveStats.pending }}</div>
          <div class="stat-label">待审批</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #38a169, #48bb78);">
          <div class="stat-value">{{ leaveStats.approved }}</div>
          <div class="stat-label">已批准</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #e53e3e, #fc8181);">
          <div class="stat-value">{{ leaveStats.rejected }}</div>
          <div class="stat-label">已拒绝</div>
        </div>
      </el-col>
    </el-row>

    <PageBanner title="请假管理" :image="IMAGES.quickEntry.leave" />

    <div class="page-card">
      <!-- 搜索和筛选 -->
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="searchKeyword"
            placeholder="搜索员工姓名"
            clearable
            style="width: 200px;"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-select v-model="filterType" placeholder="请假类型" clearable style="width: 120px;">
            <el-option label="年假" value="年假" />
            <el-option label="事假" value="事假" />
            <el-option label="病假" value="病假" />
          </el-select>
          <el-select v-model="filterStatus" placeholder="审批状态" clearable style="width: 120px;">
            <el-option label="待审批" value="待审批" />
            <el-option label="已批准" value="已批准" />
            <el-option label="已拒绝" value="已拒绝" />
            <el-option label="已撤销" value="已撤销" />
          </el-select>
        </div>
      </div>

      <!-- 请假表格 -->
      <el-table
        :data="leaveRecords"
        stripe
        style="width: 100%"
      >
        <el-table-column prop="employeeName" label="申请人" width="100" />
        <el-table-column prop="type" label="请假类型" width="100">
          <template #default="{ row }">
            <el-tag size="small">{{ row.type }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="startDate" label="开始时间" width="170" />
        <el-table-column prop="endDate" label="结束时间" width="170" />
        <el-table-column prop="days" label="天数" width="70" align="center" />
        <el-table-column label="审批进度" width="100" align="center">
          <template #default="{ row }">
            <span v-if="row.approvalTotal > 0">{{ row.approvalNode }}/{{ row.approvalTotal }}</span>
            <span v-else class="cell-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="请假原因" show-overflow-tooltip />
        <el-table-column prop="status" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)" size="small">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" align="center">
          <template #default="{ row }">
            <el-button type="primary" link @click="openProgress(row)">进度</el-button>
            <template v-if="row.status === '待审批'">
              <el-button type="success" link @click="handleApprove(row, true)">批准</el-button>
              <el-button type="danger" link @click="handleApprove(row, false)">拒绝</el-button>
            </template>
            <span v-else class="approver-text">{{ row.approver }}</span>
            <el-button type="danger" link @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog
      v-model="showApproveDialog"
      :title="approvalApproved ? '批准请假' : '拒绝请假'"
      width="520px"
      destroy-on-close
    >
      <template v-if="approvingRecord">
        <el-alert
          v-if="fallbackHint(approvingRecord)"
          type="warning"
          :closable="false"
          show-icon
          :title="fallbackHint(approvingRecord)"
          style="margin-bottom: 16px;"
        />
        <p style="margin: 0 0 12px; color: #4a5568;">
          {{ approvingRecord.employeeName }} · {{ approvingRecord.type }} · {{ approvingRecord.days }} 天
        </p>
        <p style="margin: 0 0 16px; font-size: 13px; color: #718096;">
          原因：{{ approvingRecord.reason }}
        </p>
        <el-form label-width="80px">
          <el-form-item label="审批意见">
            <el-input
              v-model="approvalComment"
              type="textarea"
              :rows="3"
              placeholder="请输入审批意见（可选）"
            />
            <div style="margin-top: 8px;">
              <AiAssistButton
                scene="approval-comment"
                :content="approvalComment"
                :context="{
                  approved: approvalApproved,
                  employeeName: approvingRecord.employeeName,
                  type: approvingRecord.type,
                  days: approvingRecord.days,
                  reason: approvingRecord.reason
                }"
                :require-content="false"
                label="AI 生成意见"
                @apply="(text) => { approvalComment = text }"
              />
            </div>
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="showApproveDialog = false">取消</el-button>
        <el-button :type="approvalApproved ? 'success' : 'danger'" @click="confirmApprove">
          确认{{ approvalApproved ? '批准' : '拒绝' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- WO-10B：审批进度时间线 -->
    <ApprovalProgressDialog
      v-model="showProgress"
      biz-type="LEAVE"
      :biz-id="progressId"
      title="请假审批进度"
    />
  </div>
</template>

<style scoped>
.cell-muted {
  color: #a0aec0;
}

.approver-text {
  color: #a0aec0;
  font-size: 12px;
}
</style>
