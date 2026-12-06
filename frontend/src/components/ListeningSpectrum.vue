<script setup lang="ts">
import { computed } from 'vue';
import { usePlayerStore } from '../stores/player';
import AppIcon from './AppIcon.vue';

const props = defineProps<{ trackId: number | string }>();
const player = usePlayerStore();
const current = computed(() => String(player.chapter?.id) === String(props.trackId));
const message = computed(() => current.value ? player.spectrumCapability.message : '播放此声音后可查看其频谱支持情况。');
</script>

<template>
  <section class="listening-spectrum" aria-label="可选频谱支持情况">
    <details><summary><AppIcon name="AudioLines" :size="14" /><span>频谱暂不可用</span><AppIcon name="ChevronDown" :size="12" /></summary><p>{{ message }}</p><p>当前保留普通播放与收听场景，没有生成模拟频谱。</p></details>
  </section>
</template>

<style scoped>
.listening-spectrum{flex-shrink:0;padding:0 24px 12px;color:var(--text-secondary);font-size:10px;line-height:1.8;max-height:130px;overflow-y:auto;overscroll-behavior:contain}.listening-spectrum summary{display:flex;align-items:center;gap:7px;cursor:pointer;list-style:none;width:fit-content;min-height:30px}.listening-spectrum summary::-webkit-details-marker{display:none}.listening-spectrum summary:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.listening-spectrum p{margin:5px 0;overflow-wrap:anywhere}.listening-spectrum summary>span{flex:1}
@media(max-width:720px){.listening-spectrum{padding-inline:16px}}
</style>
