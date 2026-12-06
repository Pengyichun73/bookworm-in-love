<script setup lang="ts">
defineProps<{ visible: boolean; layer: number }>();
</script>

<template><Teleport to="body"><div v-if="visible" class="overlay-mobile-backdrop" :style="{ zIndex: layer - 1 }" aria-hidden="true" /></Teleport></template>

<style scoped>
.overlay-mobile-backdrop{position:fixed;inset:0;background:#0009;touch-action:none}
</style>
