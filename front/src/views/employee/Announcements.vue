<script setup>
import { ref, computed, onMounted } from 'vue'
import { useEmployeeStore } from '../../stores/employee'
import { IMAGES } from '../../constants/images'

const employeeStore = useEmployeeStore()

const searchKeyword = ref('')
const filterType = ref('')

const filteredAnnouncements = computed(() => {
  let result = employeeStore.announcements

  if (searchKeyword.value) {
    result = result.filter(item =>
      item.title.includes(searchKeyword.value) ||
      item.content.includes(searchKeyword.value)
    )
  }

  if (filterType.value) {
    result = result.filter(item => item.type === filterType.value)
  }

  return result
})

onMounted(() => {
  employeeStore.fetchAnnouncements(1)
})

const showDetail = ref(false)
const currentAnnouncement = ref(null)

const viewDetail = (announcement) => {
  currentAnnouncement.value = announcement
  showDetail.value = true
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
  <div class="announcements">
    <div class="page-card">
      <div class="page-header">
        <span class="page-title">公告通知</span>
      </div>

      <!-- 搜索和筛选 -->
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="searchKeyword"
            placeholder="搜索公告标题或内容"
            clearable
            style="width: 280px;"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-select
            v-model="filterType"
            placeholder="公告类型"
            clearable
            style="width: 120px;"
          >
            <el-option label="重要" value="重要" />
            <el-option label="通知" value="通知" />
          </el-select>
        </div>
      </div>

      <!-- 公告列表 -->
      <div class="announcement-cards">
        <div
          v-for="item in filteredAnnouncements"
          :key="item.id"
          class="announcement-card"
          @click="viewDetail(item)"
        >
          <div class="card-header">
            <el-tag :type="getTypeTag(item.type)" size="small">{{ item.type }}</el-tag>
            <span class="card-date">{{ item.publishDate }}</span>
          </div>
          <h3 class="card-title">{{ item.title }}</h3>
          <p class="card-content">{{ item.content }}</p>
          <div class="card-footer">
            <span class="publisher">
              <el-icon><OfficeBuilding /></el-icon>
              {{ item.publisher }}
            </span>
            <span class="views">
              <el-icon><View /></el-icon>
              {{ item.views }}次浏览
            </span>
          </div>
        </div>
      </div>

      <!-- 空状态 -->
      <el-empty
        v-if="filteredAnnouncements.length === 0"
        :image="IMAGES.empty.announcement"
        description="暂无公告"
      />
    </div>

    <!-- 公告详情弹窗 -->
    <el-dialog
      v-model="showDetail"
      :title="currentAnnouncement?.title"
      width="600px"
      destroy-on-close
    >
      <div v-if="currentAnnouncement" class="announcement-detail">
        <div class="detail-meta">
          <el-tag :type="getTypeTag(currentAnnouncement.type)" size="small">
            {{ currentAnnouncement.type }}
          </el-tag>
          <span>发布日期：{{ currentAnnouncement.publishDate }}</span>
          <span>发布部门：{{ currentAnnouncement.publisher }}</span>
        </div>
        <el-divider />
        <div class="detail-content">
          {{ currentAnnouncement.content }}
        </div>
      </div>
      <template #footer>
        <el-button @click="showDetail = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.announcement-cards {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.announcement-card {
  background: #f8fafc;
  border-radius: 8px;
  padding: 20px;
  cursor: pointer;
  transition: all 0.3s;
  border: 1px solid transparent;
}

.announcement-card:hover {
  background: white;
  border-color: #3182ce;
  box-shadow: 0 4px 12px rgba(49, 130, 206, 0.1);
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}

.card-date {
  font-size: 12px;
  color: #a0aec0;
}

.card-title {
  font-size: 16px;
  font-weight: 600;
  color: #1a2736;
  margin-bottom: 8px;
}

.card-content {
  font-size: 14px;
  color: #718096;
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.card-footer {
  display: flex;
  justify-content: space-between;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid #e2e8f0;
}

.publisher, .views {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: #a0aec0;
}

.announcement-detail {
  padding: 0 10px;
}

.detail-meta {
  display: flex;
  align-items: center;
  gap: 16px;
  font-size: 13px;
  color: #718096;
}

.detail-content {
  font-size: 15px;
  color: #4a5568;
  line-height: 1.8;
}
</style>
