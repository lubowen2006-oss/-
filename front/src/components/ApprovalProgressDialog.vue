<script setup>
import { ref, watch } from 'vue'
import { getApprovalInstance } from '../api/approval'
import ApprovalTimeline from './ApprovalTimeline.vue'

/**
 * WO-10B：审批进度弹窗。打开时拉取时间线，员工/管理员四个业务页共用。
 */
const props = defineProps({
  modelValue: {
    type: Boolean,
    default: false
  },
  bizType: {
    type: String,
    default: 'LEAVE'
  },
  bizId: {
    type: [Number, String],
    default: null
  },
  title: {
    type: String,
    default: '审批进度'
  }
})

const emit = defineEmits(['update:modelValue'])

const instance = ref(null)
const loading = ref(false)
const error = ref('')

const close = () => emit('update:modelValue', false)

async function load() {
  if (props.bizId == null || props.bizId === '') {
    instance.value = null
    error.value = '缺少业务 ID，无法加载审批进度'
    return
  }
  loading.value = true
  error.value = ''
  instance.value = null
  try {
    const res = await getApprovalInstance(props.bizType, props.bizId)
    instance.value = res.data || null
    if (!instance.value) {
      error.value = '暂无审批流程'
    }
  } catch (e) {
    // 历史无实例数据后端会返回业务错误；这里降级为空状态，不阻塞页面
    error.value = e?.message || '暂无审批流程'
  } finally {
    loading.value = false
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) load()
  }
)

watch(
  () => [props.bizType, props.bizId],
  () => {
    if (props.modelValue) load()
  }
)
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    :title="title"
    width="640px"
    destroy-on-close
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div v-loading="loading" class="progress-dialog-body">
      <el-empty
        v-if="!loading && error"
        :description="error"
        :image-size="80"
      />
      <ApprovalTimeline v-else-if="instance" :instance="instance" />
      <el-empty
        v-else-if="!loading"
        description="暂无审批流程"
        :image-size="80"
      />
      <div v-else class="progress-placeholder">加载中…</div>
    </div>
    <template #footer>
      <el-button @click="close">关闭</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.progress-dialog-body {
  min-height: 160px;
}

.progress-placeholder {
  padding: 48px 0;
  text-align: center;
  color: #94a3b8;
  font-size: 13px;
}
</style>
