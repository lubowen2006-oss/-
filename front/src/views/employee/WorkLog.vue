<script setup>
import { ref, computed, reactive, onMounted } from 'vue'
import { useUserStore } from '../../stores/user'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import { IMAGES } from '../../constants/images'
import AiAssistButton from '../../components/AiAssistButton.vue'

const userStore = useUserStore()
const employeeStore = useEmployeeStore()

const searchKeyword = ref('')

const workLogs = computed(() => {
  const empId = userStore.userId
  if (!empId) return []
  let result = employeeStore.getWorkLogs(empId)
  if (searchKeyword.value) {
    result = result.filter(item =>
      item.content.includes(searchKeyword.value)
    )
  }
  return result.reverse()
})

// 新建日志弹窗
const showNewLog = ref(false)
const newLog = reactive({
  date: '',
  content: ''
})

const rules = {
  date: [{ required: true, message: '请选择日期', trigger: 'change' }],
  content: [{ required: true, message: '请输入工作内容', trigger: 'blur' }]
}

const formRef = ref(null)

onMounted(() => {
  employeeStore.fetchWorkLogs(userStore.userId)
})

const submitLog = async () => {
  if (!formRef.value) return

  try {
    await formRef.value.validate()
  } catch {
    return
  }

  try {
    await ElMessageBox.confirm('确定要提交工作日志吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'info'
    })
    await employeeStore.submitWorkLog({
      employeeId: userStore.userId,
      date: newLog.date,
      content: newLog.content
    })
    ElMessage.success('工作日志已提交')
    showNewLog.value = false
    newLog.date = ''
    newLog.content = ''
  } catch {
    // 取消或提交失败
  }
}

// 编辑日志
const editingLog = ref(null)
const showEditLog = ref(false)
const editLog = reactive({
  date: '',
  content: ''
})

const openEditDialog = (log) => {
  editingLog.value = log
  editLog.date = log.date
  editLog.content = log.content
  showEditLog.value = true
}

const submitEditLog = async () => {
  if (!editLog.date || !editLog.content) {
    ElMessage.warning('请填写完整信息')
    return
  }
  try {
    await ElMessageBox.confirm('确定要修改工作日志吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'info'
    })
    await employeeStore.updateWorkLog(editingLog.value.id, {
      logDate: editLog.date,
      content: editLog.content
    }, userStore.userId)
    ElMessage.success('工作日志已更新')
    showEditLog.value = false
    editingLog.value = null
  } catch {
    // 取消操作
  }
}

// 删除日志
const handleDeleteLog = async (log) => {
  try {
    await ElMessageBox.confirm('确定要删除该工作日志吗？删除后无法恢复。', '警告', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await employeeStore.deleteWorkLog(log.id, userStore.userId)
    ElMessage.success('工作日志已删除')
  } catch {
    // 取消或删除失败
  }
}
</script>

<template>
  <div class="work-log">
    <div class="page-card">
      <div class="page-header">
        <span class="page-title">工作日志</span>
        <el-button type="primary" @click="showNewLog = true">
          <el-icon><EditPen /></el-icon> 提交日志
        </el-button>
      </div>

      <!-- 搜索 -->
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="searchKeyword"
            placeholder="搜索工作内容"
            clearable
            style="width: 280px;"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
        </div>
      </div>

      <!-- 日志时间线 -->
      <el-timeline v-if="workLogs.length > 0">
        <el-timeline-item
          v-for="log in workLogs"
          :key="log.id"
          :timestamp="log.date"
          placement="top"
          :type="log.status === '已提交' ? 'success' : 'primary'"
        >
          <div class="log-card">
            <div class="log-header">
              <span class="log-date">{{ log.date }}</span>
              <div class="log-actions">
                <el-button type="primary" link @click="openEditDialog(log)">编辑</el-button>
                <el-button type="danger" link @click="handleDeleteLog(log)">删除</el-button>
                <el-tag size="small" type="success">{{ log.status }}</el-tag>
              </div>
            </div>
            <div class="log-content">{{ log.content }}</div>
          </div>
        </el-timeline-item>
      </el-timeline>

      <el-empty
        v-else
        :image="IMAGES.empty.log"
        description="暂无工作日志"
      />
    </div>

    <!-- 新建日志弹窗 -->
    <el-dialog
      v-model="showNewLog"
      title="提交工作日志"
      width="600px"
      destroy-on-close
    >
      <el-form
        ref="formRef"
        :model="newLog"
        :rules="rules"
        label-width="80px"
      >
        <el-form-item label="日期" prop="date">
          <el-date-picker
            v-model="newLog.date"
            type="date"
            placeholder="选择日期"
            style="width: 100%;"
            value-format="YYYY-MM-DD"
          />
        </el-form-item>

        <el-form-item label="工作内容" prop="content">
          <el-input
            v-model="newLog.content"
            type="textarea"
            :rows="6"
            placeholder="请详细描述今天的工作内容..."
          />
          <div style="margin-top: 8px;">
            <AiAssistButton
              scene="work-log"
              :content="newLog.content"
              :context="{ date: newLog.date }"
              :require-content="false"
              label="AI 生成日志"
              @apply="(text) => { newLog.content = text }"
            />
          </div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="showNewLog = false">取消</el-button>
        <el-button type="primary" @click="submitLog">提交</el-button>
      </template>
    </el-dialog>

    <!-- 编辑日志弹窗 -->
    <el-dialog
      v-model="showEditLog"
      title="编辑工作日志"
      width="600px"
      destroy-on-close
    >
      <el-form
        :model="editLog"
        label-width="80px"
      >
        <el-form-item label="日期">
          <el-date-picker
            v-model="editLog.date"
            type="date"
            placeholder="选择日期"
            style="width: 100%;"
            value-format="YYYY-MM-DD"
          />
        </el-form-item>

        <el-form-item label="工作内容">
          <el-input
            v-model="editLog.content"
            type="textarea"
            :rows="6"
            placeholder="请详细描述今天的工作内容..."
          />
          <div style="margin-top: 8px;">
            <AiAssistButton
              scene="work-log"
              :content="editLog.content"
              :context="{ date: editLog.date }"
              :require-content="false"
              label="AI 润色"
              @apply="(text) => { editLog.content = text }"
            />
          </div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="showEditLog = false">取消</el-button>
        <el-button type="primary" @click="submitEditLog">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.log-card {
  background: #f8fafc;
  border-radius: 8px;
  padding: 16px;
  border: 1px solid #e2e8f0;
}

.log-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}

.log-date {
  font-weight: 600;
  color: #1a2736;
}

.log-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

.log-content {
  color: #4a5568;
  line-height: 1.6;
  font-size: 14px;
}
</style>
