<script setup>
defineProps({
  title: { type: String, required: true },
  image: { type: String, required: true }
})
</script>

<template>
  <div class="page-banner">
    <div class="page-banner-bg" :style="{ backgroundImage: `url(${image})` }" />
    <div class="page-banner-content">
      <span class="page-banner-title">{{ title }}</span>
      <div v-if="$slots.default" class="page-banner-actions">
        <slot />
      </div>
    </div>
  </div>
</template>
