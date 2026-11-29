<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useUserStore } from '../../stores/user'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '../../api/request'
import UserAvatar from '../../components/UserAvatar.vue'
import ImageUpload from '../../components/ImageUpload.vue'
import { IMAGES } from '../../constants/images'

const userStore = useUserStore()
const employeeStore = useEmployeeStore()

async function loadDepartmentName() {
  await employeeStore.fetchDepartments()
  const deptName = employeeStore.getDepartmentName(userStore.userDepartmentId)
  userInfo.department = deptName
  editForm.department = deptName
}

onMounted(loadDepartmentName)

const isEditing = ref(false)
const loading = ref(false)

const userInfo = reactive({
  name: userStore.userInfo.realName || userStore.userInfo.name || '',
  gender: userStore.userInfo.gender || '',
  department: '',
  position: userStore.userInfo.position || '',
  email: userStore.userInfo.email || '',
  phone: userStore.userInfo.phone || '',
  avatar: userStore.userInfo.avatar || ''
})

const editForm = reactive({ ...userInfo })

const employmentStatus = computed(() => {
  const status = userStore.userInfo?.status
  if (status === 0) {
    return { text: '离职', type: 'danger' }
  }
  return { text: '在职', type: 'success' }
})

const handleEdit = () => {
  Object.assign(editForm, userInfo)
  isEditing.value = true
}

const handleCancel = () => {
  Object.assign(editForm, userInfo)
  isEditing.value = false
}

const handleSave = async () => {
  try {
    await ElMessageBox.confirm('确定要保存修改吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'info'
    })

    loading.value = true
    // 调用后端 API 持久化
    await request.put('/user/update', {
      id: userStore.userId,
      realName: editForm.name,
      email: editForm.email,
      phone: editForm.phone,
      gender: editForm.gender,
      avatar: editForm.avatar || null
    })
    // 更新本地 store
    Object.assign(userInfo, editForm)
    userStore.updateUserInfo({
      realName: editForm.name,
      email: editForm.email,
      phone: editForm.phone,
      gender: editForm.gender,
      avatar: editForm.avatar
    })
    isEditing.value = false
    ElMessage.success('保存成功')
  } catch {
    // 取消操作
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="my-info">
    <div class="page-card">
      <div class="page-header">
        <span class="page-title">个人信息</span>
        <div v-if="!isEditing">
          <el-button type="primary" @click="handleEdit">
            <el-icon><Edit /></el-icon> 编辑信息
          </el-button>
        </div>
        <div v-else>
          <el-button @click="handleCancel">取消</el-button>
          <el-button type="primary" :loading="loading" @click="handleSave">
            保存
          </el-button>
        </div>
      </div>

      <el-row :gutter="30">
        <!-- 头像区域 -->
        <el-col :span="6">
          <div class="avatar-section">
            <ImageUpload
              v-if="isEditing"
              v-model="editForm.avatar"
              :name="editForm.name"
              :size="120"
            />
            <UserAvatar v-else :name="userInfo.name" :src="userInfo.avatar" :size="150" />
            <div style="margin-top: 16px; text-align: center;">
              <h3 style="font-size: 18px; color: #1a2736; margin-bottom: 4px;">{{ userInfo.name }}</h3>
              <p style="color: #718096; font-size: 14px;">{{ userInfo.position || '未设置职位' }}</p>
              <el-tag :type="employmentStatus.type" style="margin-top: 8px;">{{ employmentStatus.text }}</el-tag>
            </div>
          </div>
        </el-col>

        <!-- 信息详情 -->
        <el-col :span="18">
          <el-form
            :model="isEditing ? editForm : userInfo"
            label-width="100px"
            label-position="right"
          >
            <el-divider content-position="left">基本信息</el-divider>
            <el-row :gutter="20">
              <el-col :span="12">
                <el-form-item label="姓名">
                  <el-input
                    :model-value="isEditing ? editForm.name : userInfo.name"
                    :disabled="!isEditing"
                    @update:model-value="val => { if (isEditing) editForm.name = val }"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="性别">
                  <el-input
                    :model-value="isEditing ? editForm.gender : userInfo.gender"
                    :disabled="!isEditing"
                    @update:model-value="val => { if (isEditing) editForm.gender = val }"
                  />
                </el-form-item>
              </el-col>
            </el-row>

            <el-row :gutter="20">
              <el-col :span="12">
                <el-form-item label="部门">
                  <el-input :model-value="userInfo.department" disabled placeholder="未分配" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="职位">
                  <el-input :model-value="userInfo.position" disabled placeholder="未设置职位" />
                </el-form-item>
              </el-col>
            </el-row>

            <el-divider content-position="left">联系方式</el-divider>
            <el-row :gutter="20">
              <el-col :span="12">
                <el-form-item label="邮箱">
                  <el-input
                    :model-value="isEditing ? editForm.email : userInfo.email"
                    :disabled="!isEditing"
                    @update:model-value="val => { if (isEditing) editForm.email = val }"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="手机">
                  <el-input
                    :model-value="isEditing ? editForm.phone : userInfo.phone"
                    :disabled="!isEditing"
                    @update:model-value="val => { if (isEditing) editForm.phone = val }"
                  />
                </el-form-item>
              </el-col>
            </el-row>
          </el-form>
        </el-col>
      </el-row>
    </div>
  </div>
</template>

<style scoped>
.avatar-section {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 20px;
  border-radius: 8px;
  background-size: cover;
  background-position: center;
  position: relative;
  overflow: hidden;
}

.avatar-section::before {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(248, 250, 252, 0.92), rgba(248, 250, 252, 0.96));
}

.avatar-section > * {
  position: relative;
  z-index: 1;
}
</style>
