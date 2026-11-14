<script setup>
import { computed } from 'vue'
import { formatDateTime } from '../utils/date'

/**
 * WO-10B：审批时间线（纯展示组件，不发任何请求）。
 * Props.instance 为 GET /api/approval/instance/{bizType}/{bizId} 的 data。
 */
const props = defineProps({
  instance: {
    type: Object,
    default: null
  }
})

const TASK_STATUS = {
  PENDING: { text: '待审批', tag: 'warning', timeline: 'primary' },
  APPROVED: { text: '已通过', tag: 'success', timeline: 'success' },
  REJECTED: { text: '已驳回', tag: 'danger', timeline: 'danger' },
  SKIPPED: { text: '已跳过', tag: 'info', timeline: 'info' }
}

const INSTANCE_STATUS = {
  RUNNING: { text: '审批中', tag: 'warning' },
  APPROVED: { text: '已通过', tag: 'success' },
  REJECTED: { text: '已驳回', tag: 'danger' },
  CANCELLED: { text: '已撤销', tag: 'info' }
}

const BIZ_STATUS = {
  pending: { text: '待审批', tag: 'warning' },
  approved: { text: '已批准', tag: 'success' },
  rejected: { text: '已拒绝', tag: 'danger' },
  cancelled: { text: '已撤销', tag: 'info' }
}

const ACTION_TEXT = {
  SUBMIT: '提交申请',
  APPROVE: '审批通过',
  REJECT: '审批驳回',
  SKIP: '节点跳过',
  TRANSFER: '转交审批',
  CANCEL: '撤销申请',
  OVERRIDE: '管理员兜底'
}

const ACTION_TAG = {
  SUBMIT: 'primary',
  APPROVE: 'success',
  REJECT: 'danger',
  SKIP: 'info',
  TRANSFER: 'warning',
  CANCEL: 'info',
  OVERRIDE: 'warning'
}

const nodes = computed(() =>
  [...(props.instance?.nodes || [])].sort((a, b) => (a.nodeNo || 0) - (b.nodeNo || 0))
)

const actions = computed(() =>
  [...(props.instance?.actions || [])].sort((a, b) =>
    String(a.createTime || '').localeCompare(String(b.createTime || ''))
  )
)

const instanceStatus = computed(() => INSTANCE_STATUS[props.instance?.status] || { text: props.instance?.status || '—', tag: 'info' })
const bizStatus = computed(() => BIZ_STATUS[props.instance?.bizStatus] || { text: props.instance?.bizStatus || '—', tag: 'info' })

const taskStatus = (status) => TASK_STATUS[status] || { text: status || '—', tag: 'info' }
const actionText = (action) => ACTION_TEXT[action] || action || '—'
const actionTag = (action) => ACTION_TAG[action] || 'info'

const isOverdue = (node) => {
  if (node.status !== 'PENDING' || !node.dueAt) return false
  const due = new Date(String(node.dueAt).replace(' ', 'T'))
  return !Number.isNaN(due.getTime()) && due.getTime() < Date.now()
}

const nodeTimestamp = (node) => {
  if (node.actedAt) return `处理于 ${formatDateTime(node.actedAt)}`
  if (node.dueAt) return `截止 ${formatDateTime(node.dueAt)}`
  return ''
}
</script>

<template>
  <div class="approval-timeline">
    <el-empty
      v-if="!instance"
      description="暂无审批流程"
      :image-size="80"
    />

    <template v-else>
      <div class="timeline-header">
        <div class="timeline-title">{{ instance.title || '审批流程' }}</div>
        <div class="timeline-tags">
          <el-tag :type="bizStatus.tag" size="small">{{ bizStatus.text }}</el-tag>
          <el-tag :type="instanceStatus.tag" size="small" effect="plain">{{ instanceStatus.text }}</el-tag>
          <el-tag type="info" size="small" effect="plain">
            当前节点 {{ instance.currentNode || 0 }}/{{ instance.totalNodes || 0 }}
          </el-tag>
        </div>
        <div class="timeline-meta">
          <span>申请人：{{ instance.applicantName || '—' }}</span>
          <span v-if="instance.summary">摘要：{{ instance.summary }}</span>
        </div>
      </div>

      <div class="timeline-block">
        <div class="block-title">审批节点</div>
        <el-timeline v-if="nodes.length">
          <el-timeline-item
            v-for="node in nodes"
            :key="node.nodeNo"
            :timestamp="nodeTimestamp(node)"
            placement="top"
            :type="taskStatus(node.status).timeline"
            :hollow="node.status === 'PENDING'"
          >
            <div class="timeline-card">
              <div class="timeline-card-head">
                <span class="node-name">{{ node.nodeNo }}. {{ node.nodeName || '审批节点' }}</span>
                <el-tag :type="taskStatus(node.status).tag" size="small">
                  {{ taskStatus(node.status).text }}
                </el-tag>
                <el-tag v-if="isOverdue(node)" type="danger" size="small" effect="dark">已逾期</el-tag>
              </div>
              <div class="node-meta">审批人：{{ node.assigneeName || '—' }}</div>
              <div v-if="node.comment" class="node-comment">意见：{{ node.comment }}</div>
            </div>
          </el-timeline-item>
        </el-timeline>
        <el-empty v-else description="暂无审批节点" :image-size="60" />
      </div>

      <div class="timeline-block">
        <div class="block-title">操作记录</div>
        <ul v-if="actions.length" class="action-list">
          <li v-for="(action, index) in actions" :key="`${action.action}-${index}`" class="action-item">
            <el-tag :type="actionTag(action.action)" size="small" effect="plain">
              {{ actionText(action.action) }}
            </el-tag>
            <span class="action-operator">{{ action.operatorName || '系统' }}</span>
            <span v-if="action.nodeNo" class="action-node">节点 {{ action.nodeNo }}</span>
            <span class="action-time">{{ formatDateTime(action.createTime) || '—' }}</span>
            <div v-if="action.comment" class="action-comment">{{ action.comment }}</div>
          </li>
        </ul>
        <el-empty v-else description="暂无操作记录" :image-size="60" />
      </div>
    </template>
  </div>
</template>

<style scoped>
.approval-timeline {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.timeline-header {
  padding: 14px 16px;
  border-radius: 12px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
}

.timeline-title {
  font-size: 16px;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 8px;
}

.timeline-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}

.timeline-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 18px;
  font-size: 12px;
  color: #64748b;
}

.block-title {
  font-size: 13px;
  font-weight: 600;
  color: #334155;
  margin-bottom: 12px;
}

.timeline-card {
  padding: 12px 14px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #fff;
}

.timeline-card-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.node-name {
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
}

.node-meta {
  font-size: 12px;
  color: #64748b;
}

.node-comment {
  margin-top: 6px;
  font-size: 12px;
  color: #475569;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}

.action-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.action-item {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  border: 1px solid #f1f5f9;
  border-radius: 10px;
  background: #fff;
}

.action-operator {
  font-size: 13px;
  font-weight: 600;
  color: #334155;
}

.action-node,
.action-time {
  font-size: 12px;
  color: #94a3b8;
}

.action-time {
  margin-left: auto;
}

.action-comment {
  flex-basis: 100%;
  font-size: 12px;
  color: #475569;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}
</style>
