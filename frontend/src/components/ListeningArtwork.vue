<script setup lang="ts">
import type { ListeningScene } from '../stores/appearance';
import { useListeningMotion } from '../composables/useListeningMotion';
import { useImageReveal } from '../composables/useImageReveal';
import AppIcon from './AppIcon.vue';

const props = withDefaults(defineProps<{ scene: ListeningScene; cover?: string; title: string; active?: boolean; motion?: boolean }>(), { cover: '', active: false, motion: true });
const emit = defineEmits<{ error: [] }>();
const { running } = useListeningMotion(() => props.active, () => props.motion);
const { image, ready, failed, reveal, fail } = useImageReveal(() => props.cover);
function imageFailed(event: Event) {
  if (event.target !== image.value) return;
  fail(event);
  emit('error');
}
</script>

<template>
  <div class="listening-artwork" :class="{ 'is-vinyl': scene === 'vinyl-turntable', 'is-gallery': scene === 'gallery-frame', 'is-running': running, 'motion-still': !running }">
    <div class="artwork-body">
      <div class="artwork-image"><img v-if="cover && !failed" :key="cover" ref="image" :src="cover" :alt="`${title}的封面`" :class="{ ready }" decoding="async" width="400" height="400" @load="reveal" @error="imageFailed" /><div v-else class="artwork-fallback"><AppIcon name="AudioLines" :size="52" /><span>{{ title }}</span></div></div>
      <span v-if="scene === 'vinyl-turntable'" class="vinyl-spindle" aria-hidden="true"></span>
    </div>
    <span v-if="scene === 'vinyl-turntable'" class="vinyl-tonearm" aria-hidden="true"></span>
    <span v-if="scene === 'gallery-frame'" class="gallery-bottom-line" aria-hidden="true"></span>
  </div>
</template>

<style scoped>
.listening-artwork{position:relative;aspect-ratio:1;isolation:isolate;contain:paint;background:#151719;overflow:hidden}.artwork-body{width:100%;height:100%;min-height:0}.artwork-image{width:100%;height:100%;min-height:0;overflow:hidden;background:#1a1d1c}.artwork-image img{display:block;width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity 180ms ease}.artwork-image img.ready{opacity:1}.artwork-fallback{height:100%;display:flex;align-items:center;justify-content:center;flex-direction:column;gap:16px;padding:20px;box-sizing:border-box;text-align:center;color:var(--muted);background:linear-gradient(145deg,#26322c,#141a17)}.artwork-fallback span{font-size:14px;line-height:1.6;overflow-wrap:anywhere}
.is-vinyl{background:linear-gradient(135deg,#252923,#121513);border:1px solid #ffffff12;border-radius:10px}.is-vinyl .artwork-body{position:absolute;inset:6%;width:auto;height:auto;border-radius:50%;background:radial-gradient(circle at center,#111 0 20%,transparent 21%),repeating-radial-gradient(circle at center,#171918 0 1px,#0b0d0c 2px 3px,#1a1c1b 4px 5px);box-shadow:0 10px 20px #0009,inset 0 0 0 2px #ffffff12;animation:record-turn 24s linear infinite paused}.is-vinyl .artwork-body:before{content:'';position:absolute;inset:0;border-radius:inherit;background:conic-gradient(from 30deg,transparent 0deg,#ffffff14 42deg,transparent 78deg,transparent 180deg,#ffffff10 228deg,transparent 262deg);pointer-events:none}.is-vinyl .artwork-image{position:absolute;inset:31%;width:auto;height:auto;border-radius:50%;box-shadow:0 0 0 3px #101411}.is-vinyl .artwork-fallback{gap:4px;padding:8px}.is-vinyl .artwork-fallback svg{width:26px;height:26px}.is-vinyl .artwork-fallback span{font-size:9px;max-height:32px;overflow:hidden}.vinyl-spindle{position:absolute;left:50%;top:50%;width:7px;height:7px;border-radius:50%;background:#111;box-shadow:0 0 0 2px #ffffff8c;transform:translate(-50%,-50%)}.vinyl-tonearm{position:absolute;right:8%;top:8%;height:42%;width:5px;background:linear-gradient(90deg,#777e78,#d2d7d1,#656d66);border-radius:6px;transform-origin:50% 8%;transform:rotate(23deg);box-shadow:3px 3px 8px #0008}.vinyl-tonearm:before{content:'';position:absolute;left:-5px;top:-3px;width:15px;height:15px;border-radius:50%;background:#434b44;box-shadow:inset 0 0 0 3px #acb3ad}.vinyl-tonearm:after{content:'';position:absolute;bottom:-7px;left:-2px;width:9px;height:20px;border-radius:2px;background:#b0b8b0}
.is-gallery{background:linear-gradient(135deg,#d8d0bd,#aaa28f);border-radius:3px;box-shadow:0 16px 28px #0006}.is-gallery .artwork-body{position:absolute;inset:5%;width:auto;height:auto;padding:9%;box-sizing:border-box;background:#e7e0d2;border:6px solid #33362f;box-shadow:inset 0 1px 5px #0003,0 4px 12px #0006}.is-gallery .artwork-image{box-shadow:0 0 0 1px #0003,0 2px 6px #0003}.gallery-bottom-line{position:absolute;bottom:2%;left:35%;right:35%;height:1px;background:#6e685e66}
.is-running.is-vinyl .artwork-body{animation-play-state:running}.motion-still .artwork-image img{transition:none}
@keyframes record-turn{to{transform:rotate(360deg)}}
@media(prefers-reduced-motion:reduce){.listening-artwork *{animation:none!important;transition:none!important}}
</style>
