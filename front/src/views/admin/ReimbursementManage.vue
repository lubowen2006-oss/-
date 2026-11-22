<script setup>
import { ref, computed, onMounted } from 'vue'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageBanner from '../../components/PageBanner.vue'
import { IMAGES } from '../../constants/images'
import { resolveImageSrc } from '../../utils/image'
import ApprovalProgressDialog from '../../components/ApprovalProgressDialog.vue'

const employeeStore = useEmployeeStore()

onMounted(async () => {
  await Promise.all([
    employeeStore.fetchReimbursementRecords(),
    employeeStore.fetchEmployees()
  ])
})

const filterStatus = ref('')
const searchKeyword = ref('')

const reimbursementStats = computed(() => {
  const records = employeeStore.reimbursementRecords
  return {
    total: records.length,
    pending: records.filter(r => r.status === '待审批').length,
    approved: records.filter(r => r.status === '已批准').length,
    rejected: records.filter(r => r.status === '已拒绝').length
  }
})

const reimbursementRecords = computed(() => {
  let result = employeeStore.reimbursementRecords

  if (filterStatus.value) {
    result = result.filter(item => item.status === filterStatus.value)
  }

  if (searchKeyword.value) {
    result = result.filter(item =>
      item.employeeName.includes(searchKeyword.value) ||
      item.type.includes(searchKeyword.value)
    )
  }

  return result
})

const showDetailDialog = ref(false)
const currentRecord = ref(null)
const approvalComment = ref('')

const viewDetail = (record) => {
  currentRecord.value = record
  approvalComment.value = ''
  showDetailDialog.value = true
}

const handleApprove = async (record, approved) => {
  const action = approved ? '批准' : '拒绝'
  const fallback = Number(record.approvalTotal) > 1
    ? `<div style="margin-top:8px;color:#d97706;">该申请有 ${record.approvalTotal} 级审批，管理员操作将跳过剩余节点（兜底终审）。</div>`
    : ''
  try {
    await ElMessageBox.confirm(
      `确定要${action} ${record.employeeName} 的报销申请吗？${fallback}`,
      '提示',
      {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning',
        dangerouslyUseHTMLString: !!fallback
      }
    )
    await employeeStore.approveReimbursement(record.id, approved, approvalComment.value)
    ElMessage.success(`已${action}报销申请`)
    showDetailDialog.value = false
  } catch {
    // 取消
  }
}

const handleDelete = async (record) => {
  try {
    await ElMessageBox.confirm(`确定要删除 ${record.employeeName} 的报销记录吗？`, '警告', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await employeeStore.deleteReimbursement(record.id)
    ElMessage.success('报销记录已删除')
  } catch {
    // 取消或失败
  }
}

const getStatusType = (status) => {
  const map = { '已批准': 'success', '已拒绝': 'danger', '待审批': 'warning' }
  return map[status] || 'info'
}

// WO-10B：审批进度弹窗
const showProgress = ref(false)
const progressId = ref(null)

const openProgress = (row) => {
  progressId.value = row.id
  showProgress.value = true
}
</script>

<template>
  <div class="reimbursement-manage">
    <el-row :gutter="20" style="margin-bottom: 20px;">
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-value">{{ reimbursementStats.total }}</div>
          <div class="stat-label">报销总数</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #d69e2e, #ecc94b);">
          <div class="stat-value">{{ reimbursementStats.pending }}</div>
          <div class="stat-label">待审批</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #38a169, #48bb78);">
          <div class="stat-value">{{ reimbursementStats.approved }}</div>
          <div class="stat-label">已批准</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #e53e3e, #fc8181);">
          <div class="stat-value">{{ reimbursementStats.rejected }}</div>
          <div class="stat-label">已拒绝</div>
        </div>
      </el-col>
    </el-row>

    <PageBanner title="报销管理" :image="IMAGES.empty.reimbursement" />

    <div class="page-card">
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="searchKeyword"
            placeholder="搜索员工姓名或报销类型"
            clearable
            style="width: 250px;"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-select v-model="filterStatus" placeholder="审批状态" clearable style="width: 120px;">
            <el-option label="待审批" value="待审批" />
            <el-option label="已批准" value="已批准" />
            <el-option label="已拒绝" value="已拒绝" />
          </el-select>
        </div>
      </div>

      <el-table :data="reimbursementRecords" stripe style="width: 100%">
        <el-table-column prop="employeeName" label="申请人" width="100" />
        <el-table-column prop="type" label="报销类型" width="120" />
        <el-table-column prop="amount" label="金额(元)" width="120" align="right">
          <template #default="{ row }">
            <span style="font-weight: 600; color: #e53e3e;">¥{{ row.amount.toLocaleString() }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="date" label="申请日期" width="120" />
        <el-table-column label="审批进度" width="100" align="center">
          <template #default="{ row }">
            <span v-if="row.approvalTotal > 0">{{ row.approvalNode }}/{{ row.approvalTotal }}</span>
            <span v-else class="cell-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="报销原因" show-overflow-tooltip />
        <el-table-column prop="status" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)" size="small">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="250" align="center">
          <template #default="{ row }">
            <el-button type="primary" link @click="openProgress(row)">进度</el-button>
            <el-button type="primary" link @click="viewDetail(row)">详情</el-button>
            <template v-if="row.status === '待审批'">
              <el-button type="success" link @click="handleApprove(row, true)">批准</el-button>
              <el-button type="danger" link @click="handleApprove(row, false)">拒绝</el-button>
            </template>
            <el-button type="danger" link @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="showDetailDialog" title="报销申请详情" width="620px" destroy-on-close>
      <div v-if="currentRecord">
        <el-alert
          v-if="Number(currentRecord.approvalTotal) > 1"
          type="warning"
          :closable="false"
          show-icon
          :title="`该申请有 ${currentRecord.approvalTotal} 级审批，管理员操作将跳过剩余节点（兜底终审）。`"
          style="margin-bottom: 16px;"
        />
        <el-descriptions :column="2" border>
          <el-descriptions-item label="申请人">{{ currentRecord.employeeName }}</el-descriptions-item>
          <el-descriptions-item label="报销类型">{{ currentRecord.type }}</el-descriptions-item>
          <el-descriptions-item label="金额">
            <span style="font-weight: 600; color: #e53e3e;">¥{{ currentRecord.amount.toLocaleString() }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="申请日期">{{ currentRecord.date }}</el-descriptions-item>
          <el-descriptions-item label="状态" :span="2">
            <el-tag :type="getStatusType(currentRecord.status)" size="small">{{ currentRecord.status }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="报销原因" :span="2">{{ currentRecord.reason }}</el-descriptions-item>
        </el-descriptions>
        <div v-if="currentRecord.attachments?.length" class="attachment-section">
          <div class="attachment-title">凭证图片（{{ currentRecord.attachments.length }} 张）</div>
          <div class="attachment-grid">
            <el-image
              v-for="(url, index) in currentRecord.attachments"
              :key="`${url}-${index}`"
              :src="resolveImageSrc(url)"
              fit="cover"
              :preview-src-list="currentRecord.attachments.map(resolveImageSrc)"
              :initial-index="index"
              class="attachment-image"
            />
          </div>
        </div>
        <div v-if="currentRecord.status === '待审批'" style="margin-top: 20px;">
          <el-input v-model="approvalComment" type="textarea" :rows="3" placeholder="审批意见（可选）" />
        </div>
      </div>
      <template #footer>
        <el-button @click="showDetailDialog = false">关闭</el-button>
        <template v-if="currentRecord?.status === '待审批'">
          <el-button type="danger" @click="handleApprove(currentRecord, false)">拒绝</el-button>
          <el-button type="success" @click="handleApprove(currentRecord, true)">批准</el-button>
        </template>
      </template>
    </el-dialog>

    <!-- WO-10B：审批进度时间线 -->
    <ApprovalProgressDialog
      v-model="showProgress"
      biz-type="REIMBURSEMENT"
      :biz-id="progressId"
      title="报销审批进度"
    />
  </div>
</template>

<style scoped>
.cell-muted {
  color: #a0aec0;
}

.attachment-section {
  margin-top: 20px;
}

.attachment-title {
  font-size: 14px;
  font-weight: 600;
  color: #334155;
  margin-bottom: 12px;
}

.attachment-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.attachment-image {
  width: 96px;
  height: 96px;
  border-radius: 10px;
  border: 1px solid #e2e8f0;
}
</style>
