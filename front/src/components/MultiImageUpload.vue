<script setup>
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { uploadImage } from '../api/upload'
import { resolveImageSrc } from '../utils/image'

const props = defineProps({
  modelValue: { type: Array, default: () => [] },
  max: { type: Number, default: 6 },
  disabled: { type: Boolean, default: false },
  // WO-12：minio（默认，原行为）/ oss（仅报销凭证）
  storage: { type: String, default: 'minio' },
  tip: { type: String, default: '支持 jpg/png/gif/webp，单张不超过 5MB' }
})

const emit = defineEmits(['update:modelValue'])

const uploading = ref(false)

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
  if (props.modelValue.length >= props.max) {
    ElMessage.warning(`最多上传 ${props.max} 张图片`)
    return false
  }
  return true
}

const handleUpload = async ({ file }) => {
  if (!beforeUpload(file)) return

  uploading.value = true
  try {
    const url = await uploadImage(file, props.storage)
    emit('update:modelValue', [...props.modelValue, url])
    ElMessage.success('图片上传成功')
  } catch {
    // 错误提示由 request 拦截器统一处理
  } finally {
    uploading.value = false
  }
}

const removeImage = (index) => {
  const next = props.modelValue.filter((_, i) => i !== index)
  emit('update:modelValue', next)
}
</script>

<template>
  <div class="multi-image-upload">
    <div class="image-grid">
      <div v-for="(url, index) in modelValue" :key="`${url}-${index}`" class="image-item">
        <el-image :src="resolveImageSrc(url)" fit="cover" :preview-src-list="modelValue.map(resolveImageSrc)" :initial-index="index" />
        <button v-if="!disabled" type="button" class="remove-btn" @click="removeImage(index)">
          <el-icon><Close /></el-icon>
        </button>
      </div>
      <el-upload
        v-if="modelValue.length < max && !disabled"
        class="upload-trigger"
        :show-file-list="false"
        accept="image/*"
        :disabled="uploading"
        :http-request="handleUpload"
      >
        <div class="upload-placeholder" :class="{ uploading }">
          <el-icon v-if="!uploading"><Plus /></el-icon>
          <span>{{ uploading ? '上传中...' : '上传凭证' }}</span>
        </div>
      </el-upload>
    </div>
    <p class="upload-tip">{{ tip }}，最多 {{ max }} 张（已上传 {{ modelValue.length }}/{{ max }}）</p>
  </div>
</template>

<style scoped>
.multi-image-upload {
  width: 100%;
}

.image-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.image-item {
  position: relative;
  width: 88px;
  height: 88px;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid #e2e8f0;
}

.image-item :deep(.el-image) {
  width: 100%;
  height: 100%;
}

.remove-btn {
  position: absolute;
  top: 4px;
  right: 4px;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: 50%;
  background: rgba(15, 23, 42, 0.65);
  color: #fff;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
}

.upload-trigger {
  width: 88px;
  height: 88px;
}

.upload-placeholder {
  width: 88px;
  height: 88px;
  border: 1px dashed #cbd5e1;
  border-radius: 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  color: #64748b;
  font-size: 12px;
  background: #f8fafc;
  cursor: pointer;
  transition: border-color 0.2s ease, color 0.2s ease;
}

.upload-placeholder:hover {
  border-color: #0d9488;
  color: #0d9488;
}

.upload-placeholder.uploading {
  cursor: wait;
  opacity: 0.7;
}

.upload-tip {
  margin: 10px 0 0;
  font-size: 12px;
  color: #94a3b8;
  line-height: 1.5;
}
</style>
