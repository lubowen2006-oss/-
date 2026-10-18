<script setup>
defineProps({
  image: { type: String, required: true },
  dark: { type: Boolean, default: true }
})
</script>

<template>
  <div class="page-card welcome-banner" :class="{ 'welcome-banner--light': !dark }">
    <div class="welcome-banner-bg" :style="{ backgroundImage: `url(${image})` }" />
    <div class="welcome-banner-content">
      <slot />
    </div>
  </div>
</template>
