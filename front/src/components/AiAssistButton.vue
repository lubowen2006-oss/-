<script setup>
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { aiGenerate } from '../api/ai'

const props = defineProps({
  scene: { type: String, required: true },
  content: { type: String, default: '' },
  context: { type: Object, default: () => ({}) },
  label: { type: String, default: 'AI 润色' },
  requireContent: { type: Boolean, default: true },
  size: { type: String, default: 'small' }
})

const emit = defineEmits(['apply'])

const loading = ref(false)

async function handleClick() {
  if (props.requireContent && !props.content?.trim()) {
    ElMessage.warning('请先输入内容')
    return
  }

  loading.value = true
  try {
    const res = await aiGenerate({
      scene: props.scene,
      content: props.content || '',
      context: props.context
    })
    emit('apply', res.data || '')
    ElMessage.success('AI 生成完成')
  } catch {
    // 错误由 request 拦截器处理
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <el-button
    type="primary"
    plain
    :size="size"
    :loading="loading"
    @click="handleClick"
  >
    <el-icon v-if="!loading" style="margin-right: 4px;"><MagicStick /></el-icon>
    {{ label }}
  </el-button>
</template>
