<script setup>
import { ref, nextTick, computed, onMounted } from 'vue'
import { useUserStore } from '../../stores/user'
import { aiChat } from '../../api/ai'
import { renderMarkdown } from '../../utils/markdown'
import { ElMessage } from 'element-plus'

const userStore = useUserStore()

const messages = ref([])
const inputText = ref('')
const loading = ref(false)
const chatBodyRef = ref(null)

const isAdmin = computed(() => userStore.userRole === 'admin')

const quickQuestions = computed(() => {
  if (isAdmin.value) {
    return [
      '有多少待审批的请假和报销？',
      '各部门人数是多少？',
      '最近发布了哪些公告？',
      '本月考勤异常情况汇总'
    ]
  }
  return [
    '我本月考勤情况怎么样？',
    '我有哪些待审批的请假或报销？',
    '最近的工资发放情况',
    '帮我总结一下最近的工作日志'
  ]
})

const welcomeText = computed(() =>
  isAdmin.value
    ? `你好，${userStore.userName}！我是企业 AI，已连接管理系统数据库。你可以问我待审批事项、部门人员、公告和考勤等管理相关问题。`
    : `你好，${userStore.userName}！我是企业 AI，已读取你在系统中的个人数据。你可以问我考勤、请假、工资、报销、工作日志和公告等问题。`
)

onMounted(() => {
  messages.value.push({
    role: 'assistant',
    content: welcomeText.value
  })
})

async function scrollToBottom() {
  await nextTick()
  if (chatBodyRef.value) {
    chatBodyRef.value.scrollTop = chatBodyRef.value.scrollHeight
  }
}

async function sendMessage(text) {
  const question = (text ?? inputText.value).trim()
  if (!question || loading.value) return

  inputText.value = ''
  messages.value.push({ role: 'user', content: question })
  loading.value = true
  await scrollToBottom()

  try {
    const history = messages.value
      .slice(0, -1)
      .filter(m => m.role === 'user' || m.role === 'assistant')
      .slice(-10)
      .map(m => ({ role: m.role, content: m.content }))

    const res = await aiChat({ message: question, history })
    messages.value.push({ role: 'assistant', content: res.data || '暂无回复' })
  } catch {
    messages.value.push({ role: 'assistant', content: '抱歉，AI 服务暂时不可用，请稍后重试。' })
  } finally {
    loading.value = false
    await scrollToBottom()
  }
}

function askQuick(q) {
  sendMessage(q)
}

function clearChat() {
  messages.value = [{ role: 'assistant', content: welcomeText.value }]
  ElMessage.success('对话已清空')
}
</script>

<template>
  <div class="enterprise-ai">
    <div class="ai-header page-card">
      <div class="ai-header-left">
        <div class="ai-avatar">
          <el-icon><ChatDotRound /></el-icon>
        </div>
        <div>
          <h2 class="ai-title">企业 AI</h2>
          <p class="ai-subtitle">已连接系统数据库 · 基于 Spring AI · 仅回答您权限范围内的数据</p>
        </div>
      </div>
      <el-button plain @click="clearChat">清空对话</el-button>
    </div>

    <div class="ai-body page-card">
      <div ref="chatBodyRef" class="chat-messages">
        <div
          v-for="(msg, index) in messages"
          :key="index"
          class="chat-row"
          :class="msg.role"
        >
          <div class="bubble">
            <div v-if="msg.role === 'assistant'" class="bubble-label">企业 AI</div>
            <div
              v-if="msg.role === 'assistant'"
              class="bubble-text markdown-body"
              v-html="renderMarkdown(msg.content)"
            />
            <div v-else class="bubble-text">{{ msg.content }}</div>
          </div>
        </div>
        <div v-if="loading" class="chat-row assistant">
          <div class="bubble loading-bubble">
            <span class="dot" /><span class="dot" /><span class="dot" />
          </div>
        </div>
      </div>

      <div class="quick-chips">
        <span class="chips-label">快捷提问：</span>
        <el-tag
          v-for="q in quickQuestions"
          :key="q"
          class="chip"
          effect="plain"
          round
          @click="askQuick(q)"
        >
          {{ q }}
        </el-tag>
      </div>

      <div class="chat-input-bar">
        <el-input
          v-model="inputText"
          type="textarea"
          :rows="2"
          resize="none"
          placeholder="输入你的问题，例如：我本月迟到了几次？"
          @keydown.enter.exact.prevent="sendMessage()"
        />
        <el-button
          type="primary"
          class="send-btn"
          :loading="loading"
          @click="sendMessage()"
        >
          发送
        </el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.enterprise-ai {
  max-width: 960px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 16px;
  height: calc(100vh - 120px);
}

.ai-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20px 24px;
  flex-shrink: 0;
}

.ai-header-left {
  display: flex;
  align-items: center;
  gap: 16px;
}

.ai-avatar {
  width: 48px;
  height: 48px;
  border-radius: 14px;
  background: linear-gradient(135deg, #0d9488, #2dd4bf);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
}

.ai-title {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: #0f172a;
}

.ai-subtitle {
  margin: 4px 0 0;
  font-size: 13px;
  color: #64748b;
}

.ai-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  padding: 0;
  overflow: hidden;
  min-height: 0;
}

.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.chat-row {
  display: flex;
}

.chat-row.user {
  justify-content: flex-end;
}

.chat-row.assistant {
  justify-content: flex-start;
}

.bubble {
  max-width: 78%;
  padding: 12px 16px;
  border-radius: 16px;
  line-height: 1.6;
  font-size: 14px;
  white-space: pre-wrap;
  word-break: break-word;
}

/* AI 回复按 Markdown 渲染：块级元素自行控制间距，关闭 pre-wrap */
.bubble-text.markdown-body {
  white-space: normal;
}

.markdown-body :deep(p) {
  margin: 0 0 8px;
}

.markdown-body :deep(p:last-child) {
  margin-bottom: 0;
}

.markdown-body :deep(h1),
.markdown-body :deep(h2),
.markdown-body :deep(h3),
.markdown-body :deep(h4),
.markdown-body :deep(h5),
.markdown-body :deep(h6) {
  margin: 4px 0 8px;
  font-size: 15px;
  color: #0f172a;
}

.markdown-body :deep(table) {
  width: 100%;
  margin: 8px 0;
  border-collapse: collapse;
  font-size: 13px;
}

.markdown-body :deep(th),
.markdown-body :deep(td) {
  padding: 6px 10px;
  border: 1px solid #e2e8f0;
  text-align: left;
}

.markdown-body :deep(th) {
  background: #f1f5f9;
  font-weight: 600;
}

.markdown-body :deep(ul),
.markdown-body :deep(ol) {
  margin: 6px 0;
  padding-left: 20px;
}

.markdown-body :deep(li) {
  margin: 2px 0;
}

.markdown-body :deep(code) {
  padding: 1px 5px;
  border-radius: 4px;
  background: rgba(15, 23, 42, 0.07);
  font-size: 0.9em;
}

.markdown-body :deep(pre) {
  margin: 8px 0;
  padding: 12px;
  overflow-x: auto;
  border-radius: 8px;
  background: #0f172a;
  color: #e2e8f0;
}

.markdown-body :deep(pre code) {
  padding: 0;
  background: transparent;
  color: inherit;
}

.markdown-body :deep(blockquote) {
  margin: 8px 0;
  padding-left: 10px;
  border-left: 3px solid #cbd5e1;
  color: #64748b;
}

.markdown-body :deep(a) {
  color: #0d9488;
}

.markdown-body :deep(hr) {
  margin: 10px 0;
  border: none;
  border-top: 1px solid #e2e8f0;
}

.chat-row.user .bubble {
  background: linear-gradient(135deg, #0d9488, #14b8a6);
  color: #fff;
  border-bottom-right-radius: 4px;
}

.chat-row.assistant .bubble {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  color: #334155;
  border-bottom-left-radius: 4px;
}

.bubble-label {
  font-size: 11px;
  font-weight: 600;
  color: #0d9488;
  margin-bottom: 6px;
}

.loading-bubble {
  display: flex;
  gap: 6px;
  padding: 16px 20px;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #94a3b8;
  animation: bounce 1.2s infinite ease-in-out;
}

.dot:nth-child(2) { animation-delay: 0.15s; }
.dot:nth-child(3) { animation-delay: 0.3s; }

@keyframes bounce {
  0%, 80%, 100% { transform: translateY(0); opacity: 0.4; }
  40% { transform: translateY(-6px); opacity: 1; }
}

.quick-chips {
  padding: 12px 24px;
  border-top: 1px solid #f1f5f9;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.chips-label {
  font-size: 12px;
  color: #94a3b8;
}

.chip {
  cursor: pointer;
  border-color: #99f6e4;
  color: #0f766e;
}

.chip:hover {
  background: #f0fdfa;
}

.chat-input-bar {
  display: flex;
  gap: 12px;
  padding: 16px 24px;
  border-top: 1px solid #e2e8f0;
  background: #fafbfc;
  flex-shrink: 0;
}

.chat-input-bar :deep(.el-textarea__inner) {
  border-radius: 12px;
}

.send-btn {
  align-self: flex-end;
  min-width: 88px;
  border-radius: 12px;
}
</style>
