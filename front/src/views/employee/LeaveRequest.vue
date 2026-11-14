<script setup>
import { ref, computed, reactive, onMounted } from 'vue'
import { useUserStore } from '../../stores/user'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import { IMAGES } from '../../constants/images'
import { calcWorkdays } from '../../utils/date'
import { getLeaveBalances } from '../../api/approval'
import AiAssistButton from '../../components/AiAssistButton.vue'
import ApprovalProgressDialog from '../../components/ApprovalProgressDialog.vue'

const defaultLeaveTime = [
  new Date(2000, 0, 1, 9, 0, 0),
  new Date(2000, 0, 1, 18, 0, 0)
]

const userStore = useUserStore()
const employeeStore = useEmployeeStore()

const searchKeyword = ref('')
const filterStatus = ref('')

// WO-10B：本年度额度卡片（年假 / 病假 / 事假）
const balanceYear = new Date().getFullYear()
const balances = ref([])
const balancesLoading = ref(false)
const BALANCE_META = {
  '年假': { tone: 'teal', icon: 'Calendar' },
  '病假': { tone: 'violet', icon: 'FirstAidKit' },
  '事假': { tone: 'amber', icon: 'Clock' }
}
const balanceCards = computed(() =>
  ['年假', '病假', '事假'].map(type => {
    const item = balances.value.find(balance => balance.leaveType === type)
    return {
      type,
      tone: BALANCE_META[type].tone,
      icon: BALANCE_META[type].icon,
      total: Number(item?.totalDays) || 0,
      used: Number(item?.usedDays) || 0,
      remaining: Number(item?.remainingDays) || 0
    }
  })
)

async function loadBalances() {
  balancesLoading.value = true
  try {
    const res = await getLeaveBalances(balanceYear)
    balances.value = Array.isArray(res.data) ? res.data : []
  } catch {
    balances.value = []
  } finally {
    balancesLoading.value = false
  }
}

// 我的请假记录
const myLeaveRecords = computed(() => {
  const empId = userStore.userId
  if (!empId) return []
  let result = employeeStore.getLeaveRecords(empId)

  if (searchKeyword.value) {
    result = result.filter(item =>
      item.type.includes(searchKeyword.value) ||
      item.reason.includes(searchKeyword.value)
    )
  }

  if (filterStatus.value) {
    result = result.filter(item => item.status === filterStatus.value)
  }

  return result.reverse()
})

// 新建请假弹窗
const showNewLeave = ref(false)
const newLeave = reactive({
  type: '',
  dateRange: [],
  reason: ''
})

const leaveTypes = ['年假', '事假', '病假']

const rules = {
  type: [{ required: true, message: '请选择请假类型', trigger: 'change' }],
  dateRange: [{ required: true, message: '请选择请假起止时间', trigger: 'change' }],
  reason: [{ required: true, message: '请填写请假原因', trigger: 'blur' }]
}

const formRef = ref(null)

const leaveDaysPreview = computed(() => {
  if (!newLeave.dateRange?.length || newLeave.dateRange.length < 2) return 0
  return calcWorkdays(newLeave.dateRange[0], newLeave.dateRange[1])
})

// 审批进度弹窗
const showProgress = ref(false)
const progressId = ref(null)

const openProgress = (row) => {
  progressId.value = row.id
  showProgress.value = true
}

const submitLeave = async () => {
  if (!formRef.value) return

  try {
    await formRef.value.validate()
  } catch {
    return
  }

  try {
    await ElMessageBox.confirm('确定要提交请假申请吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'info'
    })

    const startDate = newLeave.dateRange[0]
    const endDate = newLeave.dateRange[1]
    const days = calcWorkdays(startDate, endDate)
    if (days <= 0) {
      ElMessage.warning('请假时间必须包含工作日')
      return
    }

    const user = userStore.userInfo
    await employeeStore.submitLeaveRequest({
      employeeId: user.id,
      employeeName: user.realName || user.name,
      type: newLeave.type,
      startDate,
      endDate,
      days,
      reason: newLeave.reason
    })

    ElMessage.success('请假申请已提交')
    showNewLeave.value = false
    resetForm()
    await loadBalances()
  } catch {
    // 取消确认或 API 错误（错误提示由 request 拦截器处理）
  }
}

const resetForm = () => {
  newLeave.type = ''
  newLeave.dateRange = []
  newLeave.reason = ''
}

onMounted(() => {
  employeeStore.fetchLeaveRecords(userStore.userId)
  loadBalances()
})

const getStatusType = (status) => {
  const map = {
    '已批准': 'success',
    '已拒绝': 'danger',
    '已撤销': 'info',
    '待审批': 'warning'
  }
  return map[status] || 'info'
}

const handleCancel = async (record) => {
  try {
    await ElMessageBox.confirm('确定要撤销该请假申请吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await employeeStore.cancelLeave(record.id)
    ElMessage.success('请假申请已撤销')
  } catch {
    // 取消或 API 失败
  }
}
</script>

<template>
  <div class="leave-request">
    <!-- WO-10B：本年度 3 类额度卡片 -->
    <div v-loading="balancesLoading" class="balance-section">
      <div class="balance-caption">{{ balanceYear }} 年度假期额度</div>
      <el-row :gutter="16">
        <el-col v-for="card in balanceCards" :key="card.type" :xs="24" :sm="8">
          <div class="stat-card balance-card" :class="`tone-${card.tone}`">
            <div class="balance-head">
              <span>{{ card.type }}</span>
              <el-icon><component :is="card.icon" /></el-icon>
            </div>
            <div class="stat-value">
              {{ card.remaining }}<small> / {{ card.total }}</small>
            </div>
            <div class="stat-label">剩余 / 总额（天）</div>
          </div>
        </el-col>
      </el-row>
    </div>

    <div class="page-card">
      <div class="page-header">
        <span class="page-title">请假申请</span>
        <el-button type="primary" @click="showNewLeave = true">
          <el-icon><Plus /></el-icon> 新建请假
        </el-button>
      </div>

      <!-- 搜索和筛选 -->
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="searchKeyword"
            placeholder="搜索请假类型或原因"
            clearable
            style="width: 250px;"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-select
            v-model="filterStatus"
            placeholder="审批状态"
            clearable
            style="width: 120px;"
          >
            <el-option label="待审批" value="待审批" />
            <el-option label="已批准" value="已批准" />
            <el-option label="已拒绝" value="已拒绝" />
            <el-option label="已撤销" value="已撤销" />
          </el-select>
        </div>
      </div>

      <!-- 请假记录表格 -->
      <el-table
        :data="myLeaveRecords"
        stripe
        style="width: 100%"
      >
        <el-table-column prop="type" label="请假类型" width="100" />
        <el-table-column prop="startDate" label="开始时间" width="170" />
        <el-table-column prop="endDate" label="结束时间" width="170" />
        <el-table-column prop="days" label="请假天数" width="100" align="center" />
        <el-table-column label="审批进度" width="100" align="center">
          <template #default="{ row }">
            <span v-if="row.approvalTotal > 0">{{ row.approvalNode }}/{{ row.approvalTotal }}</span>
            <span v-else class="cell-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="请假原因" show-overflow-tooltip />
        <el-table-column prop="status" label="审批状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)" size="small">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="approver" label="审批人" width="100" />
        <el-table-column label="操作" width="140" align="center">
          <template #default="{ row }">
            <el-button type="primary" link @click="openProgress(row)">进度</el-button>
            <el-button v-if="row.status === '待审批'" type="warning" link @click="handleCancel(row)">撤销</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- 空状态 -->
      <el-empty
        v-if="myLeaveRecords.length === 0"
        :image="IMAGES.empty.leave"
        description="暂无请假记录"
      />
    </div>

    <!-- 新建请假弹窗 -->
    <el-dialog
      v-model="showNewLeave"
      title="新建请假申请"
      width="560px"
      destroy-on-close
    >
      <el-form
        ref="formRef"
        :model="newLeave"
        :rules="rules"
        label-width="80px"
      >
        <el-form-item label="请假类型" prop="type">
          <el-select v-model="newLeave.type" placeholder="请选择请假类型" style="width: 100%;">
            <el-option
              v-for="item in leaveTypes"
              :key="item"
              :label="item"
              :value="item"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="请假时间" prop="dateRange">
          <el-date-picker
            v-model="newLeave.dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            style="width: 100%;"
            value-format="YYYY-MM-DD HH:mm:ss"
            format="YYYY-MM-DD HH:mm:ss"
            :default-time="defaultLeaveTime"
          />
          <div
            v-if="newLeave.dateRange?.length === 2"
            class="workday-preview"
            :class="{ 'workday-preview--warn': leaveDaysPreview === 0 }"
          >
            {{ leaveDaysPreview > 0
              ? `预计 ${leaveDaysPreview} 个工作日（服务端复核）`
              : '所选时间不含工作日，请重新选择' }}
          </div>
        </el-form-item>

        <el-form-item label="请假原因" prop="reason">
          <el-input
            v-model="newLeave.reason"
            type="textarea"
            :rows="4"
            placeholder="请输入请假原因"
          />
          <div style="margin-top: 8px;">
            <AiAssistButton
              scene="leave-reason"
              :content="newLeave.reason"
              :context="{ type: newLeave.type, days: leaveDaysPreview }"
              label="AI 润色原因"
              @apply="(text) => { newLeave.reason = text }"
            />
          </div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="showNewLeave = false">取消</el-button>
        <el-button type="primary" @click="submitLeave">提交</el-button>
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
.balance-section {
  margin-bottom: 20px;
}

.balance-caption {
  font-size: 13px;
  font-weight: 600;
  color: #64748b;
  margin-bottom: 10px;
}

.balance-card {
  cursor: default;
}

.balance-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 6px;
  opacity: 0.92;
}

.balance-card .stat-value small {
  font-size: 15px;
  font-weight: 500;
  opacity: 0.75;
}

.cell-muted {
  color: #a0aec0;
}

.workday-preview {
  margin-top: 6px;
  font-size: 12px;
  color: #0d9488;
}

.workday-preview--warn {
  color: #d97706;
}
</style>
