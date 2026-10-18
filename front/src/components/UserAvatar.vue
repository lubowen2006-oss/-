<script setup>
import { computed } from 'vue'
import { resolveImageSrc } from '../utils/image'

const props = defineProps({
  name: { type: String, default: '用户' },
  src: { type: String, default: '' },
  size: { type: Number, default: 36 }
})

const displayName = computed(() => (props.name || '用户').charAt(0))
const imageSrc = computed(() => resolveImageSrc(props.src))
</script>

<template>
  <el-avatar :size="size" :src="imageSrc || undefined" class="user-avatar-el">
    {{ displayName }}
  </el-avatar>
</template>

<style scoped>
.user-avatar-el {
  background: linear-gradient(135deg, #0d9488, #2dd4bf);
  color: #fff;
  font-weight: 600;
  flex-shrink: 0;
}
</style>
