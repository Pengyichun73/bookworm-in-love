<script setup lang="ts">
import { ref } from 'vue';
import { photoSoundscapes, type PhotoSoundscapeId } from '../data/soundscapes';
import { useAppearanceStore } from '../stores/appearance';
import { useDeferredImage } from '../composables/useDeferredImage';
import AppIcon from './AppIcon.vue';
import DragRail from './DragRail.vue';

defineProps<{ selected: PhotoSoundscapeId }>();
defineEmits<{ select: [scene: PhotoSoundscapeId] }>();
const appearance = useAppearanceStore();
const root = ref<HTMLElement>();
const { requested } = useDeferredImage(root);
const saveData = Boolean((navigator as Navigator & { connection?: { saveData?: boolean } }).connection?.saveData);
const failed = ref(new Set<string>());
function fail(id: string) { failed.value = new Set([...failed.value, id]); }
</script>

<template>
  <section ref="root" class="soundscape-shelf" aria-labelledby="soundscape-title">
    <header><div><span class="eyebrow">A LITTLE ROOM TO LISTEN</span><h2 id="soundscape-title">换一种光线，继续听。</h2><p>三幅原创声景。选择后同步首页与收听背景，不改变当前歌曲。</p></div><label><input v-model="appearance.motion" type="checkbox" /><span>轻动态</span><AppIcon :name="appearance.motion ? 'Waves' : 'Moon'" :size="14" /></label></header>
    <DragRail label="原创收听声景">
      <article v-for="scene in photoSoundscapes" :key="scene.id" class="soundscape-tile" :class="{ selected: selected === scene.id }" :style="{ '--tile-color': scene.color }">
        <img v-if="requested && !saveData && !failed.has(scene.id)" :src="scene.image" alt="" width="1672" height="941" loading="lazy" fetchpriority="low" decoding="async" draggable="false" @error="fail(scene.id)" />
        <div class="soundscape-tile-scrim"></div><span class="soundscape-index">{{ scene.index }} / {{ scene.mood }}</span>
        <div class="soundscape-tile-copy"><h3>{{ scene.name }}</h3><p>{{ scene.caption }}</p></div>
        <button type="button" data-rail-drag :aria-pressed="selected === scene.id" :aria-label="`将${scene.name}设为首页和收听背景`" @click="$emit('select', scene.id)"><AppIcon :name="selected === scene.id ? 'Check' : 'ArrowUpRight'" :size="18" /><span>{{ selected === scene.id ? '当前预览' : '选用声景' }}</span></button>
      </article>
    </DragRail>
  </section>
</template>

<style scoped>
.soundscape-shelf{min-width:0}.soundscape-shelf>header{display:flex;align-items:flex-end;justify-content:space-between;gap:20px;margin-bottom:12px}.soundscape-shelf h2{font-size:clamp(22px,2.4vw,30px);letter-spacing:-.045em;margin-top:7px;font-weight:750}.soundscape-shelf header p{font-size:12px;line-height:1.8;color:var(--muted);margin-top:8px}.soundscape-shelf header label{flex-shrink:0;display:flex;align-items:center;gap:8px;min-height:36px;font-size:12px;color:var(--muted);cursor:pointer}.soundscape-shelf input{accent-color:var(--primary);width:16px;height:16px}
.soundscape-tile{position:relative;isolation:isolate;overflow:hidden;width:clamp(290px,40%,470px);aspect-ratio:1.75;border:1px solid #ffffff19;border-radius:12px;background:var(--tile-color);color:#fff;transition:transform 200ms ease,border-color 200ms ease}.soundscape-tile>img{position:absolute;width:100%;height:100%;object-fit:cover;inset:0;transition:transform 650ms cubic-bezier(.2,.7,.2,1)}.soundscape-tile-scrim{position:absolute;inset:0;background:linear-gradient(0deg,#090d11dc,transparent 95%),linear-gradient(90deg,#090d112e,transparent)}.soundscape-index{position:absolute;top:18px;left:20px;font-size:10px;letter-spacing:.14em;color:#ffffffbd}.soundscape-tile-copy{position:absolute;bottom:25px;left:20px;right:72px;pointer-events:none}.soundscape-tile h3{font-size:26px;letter-spacing:-.04em;font-weight:700}.soundscape-tile-copy p{font-size:12px;color:#ffffffc4;margin-top:7px;line-height:1.65}.soundscape-tile button{position:absolute;inset:0;display:flex;align-items:flex-end;justify-content:flex-end;padding:24px;color:#fff;background:transparent;border-radius:inherit}.soundscape-tile button svg{padding:9px;box-sizing:content-box;background:#ffffff16;border:1px solid #ffffff38;border-radius:50%;transition:background-color 180ms ease,transform 180ms ease}.soundscape-tile button>span{position:absolute;width:1px;height:1px;overflow:hidden;clip-path:inset(50%)}.soundscape-tile.selected{border-color:#ffffff8f}.soundscape-tile.selected button svg{background:#f4f0e7;color:#16191b;border-color:transparent}.soundscape-tile:focus-within{outline:2px solid var(--focus-ring);outline-offset:2px}.soundscape-tile button:focus-visible{outline:none}
@media(hover:hover) and (pointer:fine){.soundscape-tile:hover{transform:translateY(-2px)}.soundscape-tile:hover>img{transform:scale(1.025)}.soundscape-tile button:hover svg{transform:rotate(-8deg)}}
@media(max-width:720px){.soundscape-shelf>header{align-items:flex-start;gap:10px}.soundscape-shelf header label{font-size:11px}.soundscape-shelf header label svg{display:none}.soundscape-tile{width:85%;min-width:260px}.soundscape-tile h3{font-size:23px}}
@media(prefers-reduced-motion:reduce){.soundscape-tile,.soundscape-tile>img,.soundscape-tile button svg{transition:none}.soundscape-tile:hover,.soundscape-tile:hover>img,.soundscape-tile button:hover svg{transform:none}}
</style>
