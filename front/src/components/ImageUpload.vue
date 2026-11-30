<script setup>
import { ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { uploadImage } from '../api/upload'
import { resolveImageSrc } from '../utils/image'
import UserAvatar from './UserAvatar.vue'

const props = defineProps({
  modelValue: { type: String, default: '' },
  name: { type: String, default: '用户' },
  size: { type: Number, default: 80 },
  disabled: { type: Boolean, default: false },
  tip: { type: String, default: '支持 jpg/png/gif/webp，不超过 5MB' }
})

const emit = defineEmits(['update:modelValue'])

const uploading = ref(false)
const previewSrc = computed(() => resolveImageSrc(props.modelValue))

const beforeUpload = (file) => {
  const isImage = file.type.startsWith('image/')
  const isLt5M = file.size / 1024 / 1024 < 5
  if (!isImage) {
    ElMessage.error('只能上传图片文件')
    return false
  }
  if (!isLt5M) {
    ElMessage.error('图片大小不能超过 5MB')
    return false
  }
  return true
}

const handleUpload = async ({ file }) => {
  if (!beforeUpload(file)) return

  uploading.value = true
  try {
    const url = await uploadImage(file)
    emit('update:modelValue', url)
    ElMessage.success('图片上传成功')
  } catch {
    // 错误提示由 request 拦截器统一处理
  } finally {
    uploading.value = false
  }
}

const handleRemove = () => {
  emit('update:modelValue', '')
}
</script>

<template>
  <div class="image-upload">
    <div class="image-upload-preview">
      <UserAvatar v-if="!modelValue" :name="name" :size="size" />
      <el-image
        v-else
        :src="previewSrc"
        :style="{ width: size + 'px', height: size + 'px', borderRadius: '8px' }"
        fit="cover"
      >
        <template #error>
          <div class="image-upload-error">加载失败</div>
        </template>
      </el-image>
    </div>
    <div class="image-upload-actions">
      <el-upload
        :show-file-list="false"
        :disabled="disabled || uploading"
        accept="image/*"
        :http-request="handleUpload"
      >
        <el-button type="primary" size="small" :loading="uploading" :disabled="disabled">
          <el-icon><Upload /></el-icon>
          {{ uploading ? '上传中...' : '上传图片' }}
        </el-button>
      </el-upload>
      <el-button
        v-if="modelValue && !disabled"
        type="danger"
        size="small"
        link
        @click="handleRemove"
      >
        移除
      </el-button>
      <p v-if="tip" class="image-upload-tip">{{ tip }}</p>
    </div>
  </div>
</template>

<style scoped>
.image-upload {
  display: flex;
  align-items: flex-start;
  gap: 16px;
}

.image-upload-actions {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
}

.image-upload-tip {
  margin: 0;
  font-size: 12px;
  color: #a0aec0;
  line-height: 1.5;
}

.image-upload-error {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  font-size: 12px;
  color: #a0aec0;
  background: #f7fafc;
}
</style>
