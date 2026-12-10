<script setup>
import { ref, computed, reactive, onMounted, watch } from 'vue'
import { useUserStore } from '../../stores/user'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import { IMAGES } from '../../constants/images'
import MultiImageUpload from '../../components/MultiImageUpload.vue'
import AiAssistButton from '../../components/AiAssistButton.vue'
import ApprovalProgressDialog from '../../components/ApprovalProgressDialog.vue'

const userStore = useUserStore()
const employeeStore = useEmployeeStore()

onMounted(() => {
  employeeStore.fetchReimbursementRecords(userStore.userId)
})

const myRecords = computed(() => {
  return employeeStore.reimbursementRecords
    .filter(r => String(r.employeeId) === String(userStore.userId))
    .reverse()
})

const showNewDialog = ref(false)
const newRecord = reactive({
  type: '',
  amount: null,
  reason: '',
  attachments: []
})
const types = ['差旅费', '办公用品', '交通费', '培训费', '其他']

const resetForm = () => {
  newRecord.type = ''
  newRecord.amount = null
  newRecord.reason = ''
  newRecord.attachments = []
}

watch(showNewDialog, (open) => {
  if (!open) resetForm()
})

const submit = async () => {
  if (!newRecord.type || newRecord.amount == null || !newRecord.reason) {
    ElMessage.warning('请填写完整信息')
    return
  }
  if (Number(newRecord.amount) <= 0) {
    ElMessage.warning('金额必须大于 0')
    return
  }
  if (newRecord.attachments.length === 0) {
    ElMessage.warning('请至少上传 1 张凭证图片')
    return
  }

  try {
    await ElMessageBox.confirm('确定要提交报销申请吗？', '提示', { type: 'info' })
    await employeeStore.addReimbursement({
      userId: userStore.userId,
      employeeName: userStore.userName,
      type: newRecord.type,
      amount: Number(newRecord.amount),
      reason: newRecord.reason,
      attachments: newRecord.attachments
    })
    ElMessage.success('报销申请已提交')
    showNewDialog.value = false
  } catch {
    // 取消或提交失败
  }
}

const getStatusType = (s) => ({ '已批准': 'success', '已拒绝': 'danger', '待审批': 'warning' })[s] || 'info'

// WO-10B：审批进度弹窗
const showProgress = ref(false)
const progressId = ref(null)

const openProgress = (row) => {
  progressId.value = row.id
  showProgress.value = true
}
</script>

<template>
  <div>
    <div class="page-card">
      <div class="page-header">
        <span class="page-title">报销申请</span>
        <el-button type="primary" @click="showNewDialog = true"><el-icon><Plus /></el-icon> 提交报销</el-button>
      </div>
      <el-table :data="myRecords" stripe style="width: 100%">
        <el-table-column prop="type" label="报销类型" width="120" />
        <el-table-column prop="amount" label="金额(元)" width="120" align="right">
          <template #default="{ row }"><span style="font-weight:600;color:#e53e3e;">¥{{ row.amount.toLocaleString() }}</span></template>
        </el-table-column>
        <el-table-column label="凭证" width="100" align="center">
          <template #default="{ row }">
            <span v-if="!row.attachments?.length" style="color:#a0aec0;">无</span>
            <el-tag v-else size="small" type="info">{{ row.attachments.length }} 张</el-tag>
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
          <template #default="{ row }"><el-tag :type="getStatusType(row.status)" size="small">{{ row.status }}</el-tag></template>
        </el-table-column>
        <el-table-column prop="approver" label="审批人" width="100" />
        <el-table-column label="操作" width="90" align="center">
          <template #default="{ row }">
            <el-button type="primary" link @click="openProgress(row)">进度</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-empty
        v-if="myRecords.length === 0"
        :image="IMAGES.empty.reimbursement"
        description="暂无报销记录"
      />
    </div>

    <el-dialog v-model="showNewDialog" title="提交报销申请" width="560px" destroy-on-close>
      <el-form :model="newRecord" label-width="80px">
        <el-form-item label="报销类型">
          <el-select v-model="newRecord.type" placeholder="请选择" style="width:100%;">
            <el-option v-for="t in types" :key="t" :label="t" :value="t" />
          </el-select>
        </el-form-item>
        <el-form-item label="金额">
          <el-input-number
            v-model="newRecord.amount"
            :min="0.01"
            :precision="2"
            :step="100"
            controls-position="right"
            placeholder="请输入金额"
            style="width: 100%;"
          />
        </el-form-item>
        <el-form-item label="报销原因">
          <el-input v-model="newRecord.reason" type="textarea" :rows="3" placeholder="请输入报销原因" />
          <div style="margin-top: 8px;">
            <AiAssistButton
              scene="reimbursement-reason"
              :content="newRecord.reason"
              :context="{ type: newRecord.type, amount: newRecord.amount }"
              label="AI 润色说明"
              @apply="(text) => { newRecord.reason = text }"
            />
          </div>
        </el-form-item>
        <el-form-item label="凭证图片">
          <MultiImageUpload v-model="newRecord.attachments" :max="6" storage="oss" tip="报销凭证存入阿里云 OSS（私有）" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showNewDialog = false">取消</el-button>
        <el-button type="primary" @click="submit">提交</el-button>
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
</style>
