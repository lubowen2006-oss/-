<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '../../stores/user'
import { useApprovalStore } from '../../stores/approval'
import {
  actApproval,
  batchActApproval,
  getApprovalAssignees,
  getApprovalInstance,
  getMyApprovalTasks,
  transferApproval
} from '../../api/approval'
import { approvalAdvice } from '../../api/ai'
import ApprovalTimeline from '../../components/ApprovalTimeline.vue'
import { formatDateTime } from '../../utils/date'

/**
 * WO-10B：员工/管理员共用审批中心。
 * 路由：/employee/approvals、/admin/approval-center（meta.permission=approval:act）。
 */
const userStore = useUserStore()
const approvalStore = useApprovalStore()

const activeTab = ref('pending')
const refreshing = ref(false)

function createTableState() {
  return {
    records: [],
    total: 0,
    pageNum: 1,
    pageSize: 10,
    loading: false,
    loaded: false
  }
}

const pending = reactive(createTableState())
const done = reactive(createTableState())
const pendingTableRef = ref(null)
const selectedRows = ref([])

const tableOf = (scope) => (scope === 'done' ? done : pending)
const currentTable = computed(() => (activeTab.value === 'done' ? done : pending))

const BIZ_TYPE = {
  LEAVE: { text: '请假', tag: 'primary' },
  REIMBURSEMENT: { text: '报销', tag: 'warning' }
}

const TASK_STATUS = {
  PENDING: { text: '待审批', tag: 'warning' },
  APPROVED: { text: '已通过', tag: 'success' },
  REJECTED: { text: '已驳回', tag: 'danger' },
  SKIPPED: { text: '已跳过', tag: 'info' }
}

const bizTypeLabel = (type) => BIZ_TYPE[type]?.text || type || '—'
const bizTypeTag = (type) => BIZ_TYPE[type]?.tag || 'info'
const taskStatusLabel = (status) => TASK_STATUS[status]?.text || status || '—'
const taskStatusTag = (status) => TASK_STATUS[status]?.tag || 'info'
const isRowSelectable = (row) => row.taskStatus === 'PENDING' && row.instanceStatus === 'RUNNING'

async function loadScope(scope) {
  const table = tableOf(scope)
  table.loading = true
  try {
    const res = await getMyApprovalTasks({
      scope,
      pageNum: table.pageNum,
      pageSize: table.pageSize
    })
    const data = res.data || {}
    table.records = Array.isArray(data.records) ? data.records : []
    table.total = Number(data.total) || 0
    table.loaded = true
  } catch {
    table.records = []
    table.total = 0
  } finally {
    table.loading = false
  }
}

async function refreshStats() {
  await approvalStore.fetchStats()
}

async function refreshAll() {
  refreshing.value = true
  try {
    await Promise.all([loadScope(activeTab.value), refreshStats()])
  } finally {
    refreshing.value = false
  }
}

async function refreshAfterAction() {
  await Promise.all([loadScope('pending'), loadScope('done'), refreshStats()])
}

function handleTabChange(name) {
  activeTab.value = name
  selectedRows.value = []
  pendingTableRef.value?.clearSelection?.()
  if (!tableOf(name).loaded) {
    loadScope(name)
  }
}

function handleSelectionChange(rows) {
  selectedRows.value = rows
}

function handlePageChange(scope, page) {
  const table = tableOf(scope)
  table.pageNum = page
  loadScope(scope)
}

function handleSizeChange(scope, size) {
  const table = tableOf(scope)
  table.pageSize = size
  table.pageNum = 1
  loadScope(scope)
}

// ------------------------------------------------------------------
// 详情
// ------------------------------------------------------------------
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailInstance = ref(null)
const detailTask = ref(null)
const detailError = ref('')

async function openDetail(row) {
  detailTask.value = row
  detailInstance.value = null
  detailError.value = ''
  detailVisible.value = true
  detailLoading.value = true
  try {
    const res = await getApprovalInstance(row.bizType, row.bizId)
    detailInstance.value = res.data || null
    if (!detailInstance.value) {
      detailError.value = '暂无审批流程'
    }
  } catch (e) {
    detailError.value = e?.message || '加载审批进度失败'
  } finally {
    detailLoading.value = false
  }
}

const detailCurrentNode = computed(() => {
  const instance = detailInstance.value
  if (!instance) return null
  return (instance.nodes || []).find((node) => node.nodeNo === instance.currentNode) || null
})

const canActInDetail = computed(() => {
  const instance = detailInstance.value
  const task = detailTask.value
  if (!instance || !task) return false
  if (instance.status !== 'RUNNING' || task.taskStatus !== 'PENDING') return false
  if (task.nodeNo !== instance.currentNode) return false
  const node = detailCurrentNode.value
  return !!node && node.status === 'PENDING' && node.assigneeId === userStore.userId
})

// ------------------------------------------------------------------
// 通过 / 驳回
// ------------------------------------------------------------------
const actionVisible = ref(false)
const actionMode = ref('approve')
const actionTask = ref(null)
const actionComment = ref('')
const actionSubmitting = ref(false)
const actionFromDetail = ref(false)

function openAction(row, mode, fromDetail = false) {
  if (!row) return
  actionTask.value = row
  actionMode.value = mode
  actionComment.value = mode === 'approve' ? '同意' : ''
  actionFromDetail.value = fromDetail
  resetAiAdvice()
  actionVisible.value = true
}

// ------------------------------------------------------------------
// WO-11：AI 风险研判（弹窗内，只读、不阻塞手动填写）
// ------------------------------------------------------------------
const aiLoading = ref(false)
const aiAdvice = ref(null)
const aiError = ref('')

const AI_RISK = {
  HIGH: { text: '高风险', tag: 'danger' },
  MEDIUM: { text: '中风险', tag: 'warning' },
  LOW: { text: '低风险', tag: 'success' }
}

const aiRisk = computed(() => AI_RISK[aiAdvice.value?.riskLevel] || { text: '未知风险', tag: 'info' })

function resetAiAdvice() {
  aiLoading.value = false
  aiAdvice.value = null
  aiError.value = ''
}

async function loadAiAdvice() {
  if (!actionTask.value?.taskId || aiLoading.value) return
  aiLoading.value = true
  aiError.value = ''
  aiAdvice.value = null
  try {
    const res = await approvalAdvice(actionTask.value.taskId)
    aiAdvice.value = res.data || null
    if (!aiAdvice.value) {
      aiError.value = 'AI 研判暂无结果，请稍后重试'
    }
  } catch (e) {
    aiError.value = e?.message || 'AI 风险研判失败，请稍后重试'
  } finally {
    aiLoading.value = false
  }
}

function fillAiSuggestion() {
  if (!aiAdvice.value?.suggestion) return
  actionComment.value = aiAdvice.value.suggestion
  ElMessage.success('已填入 AI 建议，可继续修改')
}

async function submitAction() {
  if (!actionTask.value || actionSubmitting.value) return
  const approved = actionMode.value === 'approve'
  const comment = (actionComment.value || '').trim()
  if (!approved && comment.length < 2) {
    ElMessage.warning('驳回意见不能少于 2 个字')
    return
  }
  actionSubmitting.value = true
  try {
    await actApproval(actionTask.value.taskId, approved, comment)
    ElMessage.success(approved ? '已通过该申请' : '已驳回该申请')
    actionVisible.value = false
    if (actionFromDetail.value) {
      detailVisible.value = false
    }
    await refreshAfterAction()
  } catch {
    // 业务错误由 request 拦截器统一提示
  } finally {
    actionSubmitting.value = false
  }
}

// ------------------------------------------------------------------
// 转交
// ------------------------------------------------------------------
const transferVisible = ref(false)
const transferLoading = ref(false)
const transferSubmitting = ref(false)
const transferTask = ref(null)
const transferOptions = ref([])
const transferFromDetail = ref(false)
const transferForm = reactive({ toUserId: null, comment: '' })

async function openTransfer(row, fromDetail = false) {
  if (!row) return
  transferTask.value = row
  transferFromDetail.value = fromDetail
  transferForm.toUserId = null
  transferForm.comment = ''
  transferOptions.value = []
  transferVisible.value = true
  transferLoading.value = true
  try {
    const res = await getApprovalAssignees(row.taskId)
    transferOptions.value = Array.isArray(res.data) ? res.data : []
  } catch {
    transferOptions.value = []
  } finally {
    transferLoading.value = false
  }
}

async function submitTransfer() {
  if (!transferTask.value || transferSubmitting.value) return
  if (!transferForm.toUserId) {
    ElMessage.warning('请选择转交人')
    return
  }
  transferSubmitting.value = true
  try {
    await transferApproval(transferTask.value.taskId, transferForm.toUserId, (transferForm.comment || '').trim())
    ElMessage.success('转交成功')
    transferVisible.value = false
    if (transferFromDetail.value) {
      detailVisible.value = false
    }
    await refreshAfterAction()
  } catch {
    // 业务错误由 request 拦截器统一提示
  } finally {
    transferSubmitting.value = false
  }
}

// ------------------------------------------------------------------
// 批量通过
// ------------------------------------------------------------------
const batchSubmitting = ref(false)

async function handleBatchApprove() {
  const rows = selectedRows.value.filter(isRowSelectable)
  if (!rows.length) {
    ElMessage.warning('请先选择待审批任务')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确定批量通过选中的 ${rows.length} 条审批任务吗？`,
      '批量通过',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  batchSubmitting.value = true
  try {
    const res = await batchActApproval(rows.map((row) => row.taskId), true, '批量通过')
    const data = res.data || {}
    const successCount = Number(data.successCount) || 0
    const failCount = Number(data.failCount) || 0
    if (failCount > 0) {
      const messages = [...new Set((data.results || [])
        .filter((item) => !item.success)
        .map((item) => item.message)
        .filter(Boolean))]
      const summary = messages.slice(0, 3).join('；')
      ElMessage.warning(`成功 ${successCount} 条，失败 ${failCount} 条${summary ? `：${summary}` : ''}`)
    } else {
      ElMessage.success(`批量通过成功 ${successCount} 条`)
    }
    pendingTableRef.value?.clearSelection?.()
    selectedRows.value = []
    await refreshAfterAction()
  } catch {
    // 业务错误由 request 拦截器统一提示
  } finally {
    batchSubmitting.value = false
  }
}

onMounted(async () => {
  await Promise.all([loadScope('pending'), refreshStats()])
})
</script>

<template>
  <div class="approval-center">
    <div class="page-card">
      <div class="page-header">
        <span class="page-title">审批中心</span>
        <el-button :loading="refreshing" @click="refreshAll">
          <el-icon><Refresh /></el-icon> 刷新
        </el-button>
      </div>

      <el-row :gutter="16" class="stat-row">
        <el-col :xs="24" :sm="8">
          <div class="stat-card tone-amber">
            <div class="stat-value">{{ approvalStore.pending }}</div>
            <div class="stat-label">待我审批</div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="8">
          <div class="stat-card tone-rose">
            <div class="stat-value">{{ approvalStore.overdue }}</div>
            <div class="stat-label">已逾期</div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="8">
          <div class="stat-card tone-teal">
            <div class="stat-value">{{ approvalStore.doneToday }}</div>
            <div class="stat-label">今日已办</div>
          </div>
        </el-col>
      </el-row>

      <el-tabs v-model="activeTab" class="approval-tabs" @tab-change="handleTabChange">
        <el-tab-pane label="待我审批" name="pending">
          <div class="table-toolbar">
            <div class="toolbar-left">
              <el-button
                type="success"
                :disabled="selectedRows.length === 0"
                :loading="batchSubmitting"
                @click="handleBatchApprove"
              >
                批量通过（{{ selectedRows.length }}）
              </el-button>
              <span class="toolbar-hint">仅待审批任务可勾选；批量结果允许部分成功</span>
            </div>
          </div>

          <el-table
            ref="pendingTableRef"
            v-loading="pending.loading"
            :data="pending.records"
            row-key="taskId"
            stripe
            style="width: 100%"
            @selection-change="handleSelectionChange"
          >
            <el-table-column type="selection" width="46" :selectable="isRowSelectable" />
            <el-table-column label="类型" width="82" align="center">
              <template #default="{ row }">
                <el-tag :type="bizTypeTag(row.bizType)" size="small">{{ bizTypeLabel(row.bizType) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="applicantName" label="申请人" width="100" />
            <el-table-column label="摘要" min-width="220">
              <template #default="{ row }">
                <div class="summary-title">{{ row.title }}</div>
                <div class="summary-sub">{{ row.summary }}</div>
              </template>
            </el-table-column>
            <el-table-column label="当前节点" width="150">
              <template #default="{ row }">
                <div class="node-label">{{ row.nodeNo }} · {{ row.nodeName || '审批节点' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="提交时间" width="170">
              <template #default="{ row }">{{ formatDateTime(row.createTime) || '—' }}</template>
            </el-table-column>
            <el-table-column label="截止时间" width="170">
              <template #default="{ row }">
                <span :class="{ 'text-danger': row.overdue }">
                  {{ row.dueAt ? formatDateTime(row.dueAt) : '—' }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag :type="taskStatusTag(row.taskStatus)" size="small">
                  {{ taskStatusLabel(row.taskStatus) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="228" align="center" fixed="right">
              <template #default="{ row }">
                <el-button type="primary" link @click="openDetail(row)">详情</el-button>
                <template v-if="row.taskStatus === 'PENDING' && row.instanceStatus === 'RUNNING'">
                  <el-button type="success" link @click="openAction(row, 'approve')">通过</el-button>
                  <el-button type="danger" link @click="openAction(row, 'reject')">驳回</el-button>
                  <el-button type="warning" link @click="openTransfer(row)">转交</el-button>
                </template>
              </template>
            </el-table-column>
            <template #empty>
              <el-empty description="暂无待办审批任务" :image-size="80" />
            </template>
          </el-table>

          <div v-if="pending.total > 0" class="pagination-wrap">
            <el-pagination
              background
              layout="total, sizes, prev, pager, next"
              :total="pending.total"
              :page-size="pending.pageSize"
              :current-page="pending.pageNum"
              :page-sizes="[10, 20, 50]"
              @current-change="(page) => handlePageChange('pending', page)"
              @size-change="(size) => handleSizeChange('pending', size)"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="我已审批" name="done">
          <el-table
            v-loading="done.loading"
            :data="done.records"
            row-key="taskId"
            stripe
            style="width: 100%"
          >
            <el-table-column label="类型" width="82" align="center">
              <template #default="{ row }">
                <el-tag :type="bizTypeTag(row.bizType)" size="small">{{ bizTypeLabel(row.bizType) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="applicantName" label="申请人" width="100" />
            <el-table-column label="摘要" min-width="240">
              <template #default="{ row }">
                <div class="summary-title">{{ row.title }}</div>
                <div class="summary-sub">{{ row.summary }}</div>
              </template>
            </el-table-column>
            <el-table-column label="结果" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="taskStatusTag(row.taskStatus)" size="small">
                  {{ taskStatusLabel(row.taskStatus) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="处理时间" width="180">
              <template #default="{ row }">{{ formatDateTime(row.actedAt || row.createTime) || '—' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="90" align="center" fixed="right">
              <template #default="{ row }">
                <el-button type="primary" link @click="openDetail(row)">详情</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <el-empty description="暂无已办审批记录" :image-size="80" />
            </template>
          </el-table>

          <div v-if="done.total > 0" class="pagination-wrap">
            <el-pagination
              background
              layout="total, sizes, prev, pager, next"
              :total="done.total"
              :page-size="done.pageSize"
              :current-page="done.pageNum"
              :page-sizes="[10, 20, 50]"
              @current-change="(page) => handlePageChange('done', page)"
              @size-change="(size) => handleSizeChange('done', size)"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- 详情抽屉 -->
    <el-drawer v-model="detailVisible" title="审批详情" size="520px" destroy-on-close>
      <div v-loading="detailLoading" class="drawer-body">
        <el-empty
          v-if="!detailLoading && detailError"
          :description="detailError"
          :image-size="80"
        />
        <ApprovalTimeline v-else-if="detailInstance" :instance="detailInstance" />
        <el-empty v-else-if="!detailLoading" description="暂无审批流程" :image-size="80" />
        <div v-if="detailInstance && !canActInDetail" class="drawer-hint">
          该任务已处理或已转交，请关闭后刷新列表。
        </div>
      </div>
      <template #footer>
        <div class="drawer-footer">
          <div v-if="canActInDetail" class="drawer-actions">
            <el-button type="success" @click="openAction(detailTask, 'approve', true)">通过</el-button>
            <el-button type="danger" @click="openAction(detailTask, 'reject', true)">驳回</el-button>
            <el-button type="warning" @click="openTransfer(detailTask, true)">转交</el-button>
          </div>
          <el-button @click="detailVisible = false">关闭</el-button>
        </div>
      </template>
    </el-drawer>

    <!-- 通过 / 驳回 -->
    <el-dialog
      v-model="actionVisible"
      :title="actionMode === 'approve' ? '通过审批' : '驳回审批'"
      width="520px"
      destroy-on-close
    >
      <div v-if="actionTask" class="action-summary">
        <div class="summary-title">{{ actionTask.title }}</div>
        <div class="summary-sub">
          {{ bizTypeLabel(actionTask.bizType) }} · 申请人 {{ actionTask.applicantName || '—' }}
        </div>
        <div class="summary-sub">{{ actionTask.summary }}</div>
      </div>
      <div class="ai-panel">
        <div class="ai-panel-head">
          <div>
            <div class="ai-panel-title">AI 风险研判</div>
            <div class="ai-panel-sub">后端按任务读取真实审批事实，AI 只生成摘要与建议，不会自动审批</div>
          </div>
          <el-button type="primary" plain size="small" :loading="aiLoading" @click="loadAiAdvice">
            AI 风险研判
          </el-button>
        </div>

        <el-alert
          v-if="aiError"
          :title="aiError"
          type="warning"
          :closable="false"
          show-icon
          class="ai-alert"
        />

        <div v-if="aiAdvice" class="ai-result">
          <div class="ai-tags">
            <el-tag :type="aiRisk.tag" size="small" effect="dark">{{ aiRisk.text }}</el-tag>
            <el-tag v-if="aiAdvice.fallback" type="info" size="small">AI 降级建议</el-tag>
            <span class="ai-meta">
              模型 {{ aiAdvice.model || '—' }} · 耗时 {{ aiAdvice.costMs ?? 0 }} ms
            </span>
          </div>

          <div v-if="aiAdvice.riskPoints && aiAdvice.riskPoints.length" class="ai-section">
            <div class="ai-label">风险点</div>
            <ul class="ai-points">
              <li v-for="(point, index) in aiAdvice.riskPoints" :key="index">{{ point }}</li>
            </ul>
          </div>
          <div v-else class="ai-section">
            <div class="ai-label">风险点</div>
            <div class="ai-text">未命中确定性风险规则</div>
          </div>

          <div class="ai-section">
            <div class="ai-label">风险摘要</div>
            <div class="ai-text">{{ aiAdvice.summary }}</div>
          </div>
          <div class="ai-section">
            <div class="ai-label">建议意见</div>
            <div class="ai-text ai-suggestion">{{ aiAdvice.suggestion }}</div>
          </div>

          <div class="ai-actions">
            <el-button type="success" plain size="small" @click="fillAiSuggestion">填入审批意见</el-button>
            <span class="ai-disclaimer">AI 建议仅供参考，最终由审批人决定</span>
          </div>
        </div>
        <div v-else-if="!aiLoading && !aiError" class="ai-hint">
          点击“AI 风险研判”查看风险等级、风险点与建议；研判失败不影响手动审批。
        </div>
      </div>
      <el-form label-width="80px">
        <el-form-item label="审批意见">
          <el-input
            v-model="actionComment"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            :placeholder="actionMode === 'approve' ? '默认“同意”' : '驳回意见不能少于 2 个字'"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="actionVisible = false">取消</el-button>
        <el-button
          :type="actionMode === 'approve' ? 'success' : 'danger'"
          :loading="actionSubmitting"
          @click="submitAction"
        >
          确认{{ actionMode === 'approve' ? '通过' : '驳回' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 转交 -->
    <el-dialog v-model="transferVisible" title="转交审批" width="520px" destroy-on-close>
      <el-form v-loading="transferLoading" label-width="90px">
        <el-form-item label="转交给">
          <el-select
            v-model="transferForm.toUserId"
            placeholder="请选择转交人"
            style="width: 100%"
            filterable
          >
            <el-option
              v-for="user in transferOptions"
              :key="user.id"
              :label="user.position ? `${user.realName}（${user.position}）` : user.realName"
              :value="user.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="转交说明">
          <el-input
            v-model="transferForm.comment"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="选填"
          />
        </el-form-item>
        <el-alert
          v-if="!transferLoading && transferOptions.length === 0"
          type="info"
          :closable="false"
          title="暂无可转交人"
        />
      </el-form>
      <template #footer>
        <el-button @click="transferVisible = false">取消</el-button>
        <el-button type="primary" :loading="transferSubmitting" @click="submitTransfer">
          确认转交
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.stat-row {
  margin-bottom: 18px;
}

.stat-row .el-col {
  margin-bottom: 12px;
}

.stat-card.tone-rose {
  --stat-value: #e11d48;
  --stat-glow: rgba(225, 29, 72, 0.12);
}

.approval-tabs :deep(.el-tabs__header) {
  margin-bottom: 16px;
}

.table-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
  flex-wrap: wrap;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.toolbar-hint {
  font-size: 12px;
  color: #94a3b8;
}

.summary-title {
  font-size: 13px;
  font-weight: 600;
  color: #0f172a;
  line-height: 1.5;
}

.summary-sub {
  font-size: 12px;
  color: #64748b;
  line-height: 1.6;
}

.node-label {
  font-size: 12px;
  color: #475569;
}

.text-danger {
  color: #e11d48;
  font-weight: 600;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.drawer-body {
  min-height: 220px;
}

.drawer-hint {
  margin-top: 14px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #fff7ed;
  border: 1px solid #fed7aa;
  color: #c2410c;
  font-size: 12px;
}

.drawer-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.drawer-actions {
  display: flex;
  gap: 8px;
}

.action-summary {
  padding: 12px 14px;
  border-radius: 10px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  margin-bottom: 16px;
}

.ai-panel {
  padding: 12px 14px;
  border-radius: 10px;
  background: linear-gradient(180deg, #f5f3ff 0%, #f8fafc 100%);
  border: 1px solid #ddd6fe;
  margin-bottom: 16px;
}

.ai-panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.ai-panel-title {
  font-size: 13px;
  font-weight: 600;
  color: #4c1d95;
}

.ai-panel-sub {
  margin-top: 2px;
  font-size: 12px;
  color: #7c6f9f;
  line-height: 1.5;
}

.ai-alert {
  margin-top: 10px;
}

.ai-result {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed #ddd6fe;
}

.ai-tags {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.ai-meta {
  font-size: 12px;
  color: #94a3b8;
}

.ai-section {
  margin-bottom: 10px;
}

.ai-label {
  margin-bottom: 4px;
  font-size: 12px;
  font-weight: 600;
  color: #475569;
}

.ai-text {
  font-size: 13px;
  color: #0f172a;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-all;
}

.ai-suggestion {
  padding: 8px 10px;
  border-radius: 8px;
  background: #ffffff;
  border: 1px solid #e2e8f0;
}

.ai-points {
  margin: 0;
  padding-left: 18px;
  color: #0f172a;
  font-size: 13px;
  line-height: 1.7;
}

.ai-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 4px;
}

.ai-disclaimer {
  font-size: 12px;
  color: #b45309;
}

.ai-hint {
  margin-top: 10px;
  font-size: 12px;
  color: #7c6f9f;
}

@media (max-width: 768px) {
  .drawer-footer {
    flex-direction: column;
    align-items: stretch;
  }

  .drawer-actions {
    justify-content: space-between;
  }
}
</style>
