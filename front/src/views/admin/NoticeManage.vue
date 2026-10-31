<script setup>
import { ref, computed, reactive, onMounted } from 'vue'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '../../api/request'
import AiAssistButton from '../../components/AiAssistButton.vue'

const employeeStore = useEmployeeStore()

onMounted(() => {
  employeeStore.fetchAnnouncements()
})

const searchKeyword = ref('')
const filterType = ref('')

const filteredAnnouncements = computed(() => {
  let result = employeeStore.announcements

  if (searchKeyword.value) {
    result = result.filter(a =>
      a.title.includes(searchKeyword.value) ||
      a.publisher.includes(searchKeyword.value)
    )
  }

  if (filterType.value) {
    result = result.filter(a => a.type === filterType.value)
  }

  return result
})

const showAddDialog = ref(false)
const showEditDialog = ref(false)
const currentNotice = ref(null)
const newNotice = reactive({
  title: '',
  type: '通知',
  content: '',
  publisher: '管理员'
})

const resetForm = () => {
  newNotice.title = ''
  newNotice.type = '通知'
  newNotice.content = ''
}

const addNotice = async () => {
  if (!newNotice.title || !newNotice.content) {
    ElMessage.warning('请填写完整信息')
    return
  }
  try {
    await ElMessageBox.confirm('确定要发布公告吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'info'
    })
    await request.post('/announcement/add', {
      title: newNotice.title,
      content: newNotice.content,
      type: newNotice.type === '重要' ? 'important' : 'notice',
      publisherName: newNotice.publisher
    })
    await employeeStore.fetchAnnouncements()
    ElMessage.success('公告发布成功')
    showAddDialog.value = false
    resetForm()
  } catch {
    // 取消操作
  }
}

const editNotice = (notice) => {
  currentNotice.value = { ...notice }
  showEditDialog.value = true
}

const saveEdit = async () => {
  try {
    await ElMessageBox.confirm('确定要保存修改吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'info'
    })
    await request.put('/announcement/update', {
      id: currentNotice.value.id,
      title: currentNotice.value.title,
      content: currentNotice.value.content,
      type: currentNotice.value.type === '重要' ? 'important' : 'notice'
    })
    await employeeStore.fetchAnnouncements()
    ElMessage.success('保存成功')
    showEditDialog.value = false
  } catch {
    // 取消操作
  }
}

const deleteNotice = async (notice) => {
  try {
    await ElMessageBox.confirm(`确定要删除公告 "${notice.title}" 吗？`, '警告', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await request.delete(`/announcement/delete/${notice.id}`)
    await employeeStore.fetchAnnouncements()
    ElMessage.success('删除成功')
  } catch {
    // 取消操作
  }
}

const getTypeTag = (type) => {
  const map = {
    '重要': 'danger',
    '通知': 'info',
    '新闻': 'success'
  }
  return map[type] || 'info'
}
</script>

<template>
  <div class="notice-manage">
    <div class="page-card">
      <div class="page-header">
        <span class="page-title">公告管理</span>
        <el-button type="primary" @click="showAddDialog = true">
          <el-icon><Plus /></el-icon> 发布公告
        </el-button>
      </div>

      <!-- 搜索和筛选 -->
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="searchKeyword"
            placeholder="搜索公告标题或发布部门"
            clearable
            style="width: 280px;"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-select v-model="filterType" placeholder="公告类型" clearable style="width: 120px;">
            <el-option label="重要" value="重要" />
            <el-option label="通知" value="通知" />
          </el-select>
        </div>
      </div>

      <!-- 公告表格 -->
      <el-table
        :data="filteredAnnouncements"
        stripe
        style="width: 100%"
      >
        <el-table-column prop="title" label="公告标题" min-width="200" show-overflow-tooltip />
        <el-table-column prop="type" label="类型" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="getTypeTag(row.type)" size="small">{{ row.type }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="publisher" label="发布部门" width="120" />
        <el-table-column prop="publishDate" label="发布日期" width="120" />
        <el-table-column prop="views" label="浏览量" width="80" align="center" />
        <el-table-column label="操作" width="150" align="center">
          <template #default="{ row }">
            <el-button type="primary" link @click="editNotice(row)">编辑</el-button>
            <el-button type="danger" link @click="deleteNotice(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 添加公告弹窗 -->
    <el-dialog v-model="showAddDialog" title="发布公告" width="600px" destroy-on-close>
      <el-form :model="newNotice" label-width="80px">
        <el-form-item label="公告标题">
          <el-input v-model="newNotice.title" placeholder="请输入公告标题" />
        </el-form-item>
        <el-form-item label="公告类型">
          <el-select v-model="newNotice.type" style="width: 100%;">
            <el-option label="重要" value="重要" />
            <el-option label="通知" value="通知" />
          </el-select>
        </el-form-item>
        <el-form-item label="发布部门">
          <el-input v-model="newNotice.publisher" placeholder="请输入发布部门" />
        </el-form-item>
        <el-form-item label="公告内容">
          <el-input
            v-model="newNotice.content"
            type="textarea"
            :rows="6"
            placeholder="请输入公告内容"
          />
          <div style="margin-top: 8px;">
            <AiAssistButton
              v-if="newNotice.title"
              scene="announcement-draft"
              :content="newNotice.content"
              :context="{ title: newNotice.title, type: newNotice.type }"
              :require-content="false"
              label="AI 撰写正文"
              @apply="(text) => { newNotice.content = text }"
            />
            <span v-else style="font-size: 12px; color: #718096;">填写标题后可使用 AI 撰写</span>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showAddDialog = false">取消</el-button>
        <el-button type="primary" @click="addNotice">发布</el-button>
      </template>
    </el-dialog>

    <!-- 编辑公告弹窗 -->
    <el-dialog v-model="showEditDialog" title="编辑公告" width="600px" destroy-on-close>
      <el-form v-if="currentNotice" :model="currentNotice" label-width="80px">
        <el-form-item label="公告标题">
          <el-input v-model="currentNotice.title" />
        </el-form-item>
        <el-form-item label="公告类型">
          <el-select v-model="currentNotice.type" style="width: 100%;">
            <el-option label="重要" value="重要" />
            <el-option label="通知" value="通知" />
          </el-select>
        </el-form-item>
        <el-form-item label="公告内容">
          <el-input
            v-model="currentNotice.content"
            type="textarea"
            :rows="6"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showEditDialog = false">取消</el-button>
        <el-button type="primary" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
