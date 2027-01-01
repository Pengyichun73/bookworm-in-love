<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';

const props = withDefaults(defineProps<{ value: number; max: number; label: string; step?: number; disabled?: boolean; commitOnInput?: boolean; resetKey?: string | number; formatValue?: (value: number) => string; readLiveValue?: () => number; live?: boolean; rangeStart?: number | null; rangeEnd?: number | null; rangeActive?: boolean }>(), { step: .1, disabled: false, commitOnInput: false, rangeStart: null, rangeEnd: null, rangeActive: false });
const emit = defineEmits<{ preview: [value: number | null]; commit: [value: number] }>();
const input = ref<HTMLInputElement>();
const root = ref<HTMLElement>();
let displayDocument = document;
let displayWindow: Window = window;
let paintFrame = 0;
function paint() {
  if (!props.live || !props.readLiveValue || displayDocument.hidden) return;
  if (!interacting.value && input.value && root.value) {
    const value = clamp(props.readLiveValue());
    root.value.style.setProperty('--slider-ratio', String(value / maximum.value));
    input.value.value = String(value);
    if (props.formatValue) input.value.setAttribute('aria-valuetext', props.formatValue(value));
  }
  paintFrame = displayWindow.requestAnimationFrame(paint);
}
function restoreDisplay() {
  const value = displayed.value;
  root.value?.style.setProperty('--slider-ratio', String(value / maximum.value));
  if (input.value) {
    input.value.value = String(value);
    if (props.formatValue) input.value.setAttribute('aria-valuetext', props.formatValue(value));
  }
}
function startPaint() { displayWindow.cancelAnimationFrame(paintFrame); paint(); }
const interacting = ref(false);
const draft = ref(0);
const maximum = computed(() => Number.isFinite(props.max) && props.max > 0 ? props.max : 1);
const disabled = computed(() => props.disabled || !Number.isFinite(props.max) || props.max <= 0);
const clamp = (value: number) => Math.max(0, Math.min(maximum.value, Number.isFinite(value) ? value : 0));
const displayed = computed(() => clamp(interacting.value ? draft.value : props.value));
const ratio = computed(() => displayed.value / maximum.value);
const startRatio = computed(() => props.rangeStart !== null && props.rangeStart !== undefined && Number.isFinite(props.rangeStart) && maximum.value > 0 ? clamp(props.rangeStart) / maximum.value : null);
const endRatio = computed(() => props.rangeEnd !== null && props.rangeEnd !== undefined && Number.isFinite(props.rangeEnd) && maximum.value > 0 ? clamp(props.rangeEnd) / maximum.value : null);
const rangeBandStyle = computed(() => {
  if (startRatio.value === null || endRatio.value === null || endRatio.value <= startRatio.value) return undefined;
  return { left: `${startRatio.value * 100}%`, width: `${(endRatio.value - startRatio.value) * 100}%` };
});
let releaseFrame = 0;
let lastCommitted: number | undefined;

function begin() {
  if (disabled.value || interacting.value) return;
  interacting.value = true;
  draft.value = clamp(props.live && props.readLiveValue ? props.readLiveValue() : props.value);
  lastCommitted = undefined;
}

function commit(value: number) {
  if (value === lastCommitted) return;
  lastCommitted = value;
  emit('commit', value);
}

function move(event: Event) {
  if (disabled.value) return;
  if (!interacting.value) begin();
  draft.value = clamp(Number((event.target as HTMLInputElement).value));
  emit('preview', draft.value);
  if (props.commitOnInput) commit(draft.value);
}

function finish() {
  displayWindow.cancelAnimationFrame(releaseFrame);
  if (!interacting.value) return;
  if (!disabled.value) commit(clamp(draft.value));
  interacting.value = false;
  emit('preview', null);
}

function cancel() {
  displayWindow.cancelAnimationFrame(releaseFrame);
  interacting.value = false;
  emit('preview', null);
  restoreDisplay();
}

function release() {
  if (interacting.value) releaseFrame = displayWindow.requestAnimationFrame(finish);
}

function cancelKey(event: KeyboardEvent) {
  if (!interacting.value) return;
  event.preventDefault();
  event.stopPropagation();
  cancel();
}

watch([() => props.resetKey, () => props.max, disabled], cancel);
onMounted(() => {
  displayDocument = input.value?.ownerDocument || document;
  displayWindow = displayDocument.defaultView || window;
  startPaint();
  displayDocument.addEventListener('visibilitychange', startPaint);
  displayWindow.addEventListener('pointerup', release);
  displayWindow.addEventListener('pointercancel', cancel);
  displayWindow.addEventListener('blur', cancel);
});
onBeforeUnmount(() => {
  displayWindow.cancelAnimationFrame(paintFrame);
  displayDocument.removeEventListener('visibilitychange', startPaint);
  displayWindow.cancelAnimationFrame(releaseFrame);
  displayWindow.removeEventListener('pointerup', release);
  displayWindow.removeEventListener('pointercancel', cancel);
  displayWindow.removeEventListener('blur', cancel);
  if (interacting.value) emit('preview', null);
});
watch(() => props.live, startPaint);
</script>

<template>
  <div ref="root" class="player-slider" :class="{ 'is-interacting': interacting, 'is-disabled': disabled }" :style="{ '--slider-ratio': ratio }">
    <div class="slider-rail" aria-hidden="true"><span v-if="rangeBandStyle" class="slider-range" :class="{ 'is-active': rangeActive }" :style="rangeBandStyle"></span><span class="slider-fill"></span></div>
    <span v-if="startRatio !== null" class="slider-marker marker-a" :class="{ 'is-active': rangeActive }" :style="{ left: `${startRatio * 100}%` }" aria-hidden="true"></span>
    <span v-if="endRatio !== null" class="slider-marker marker-b" :class="{ 'is-active': rangeActive }" :style="{ left: `${endRatio * 100}%` }" aria-hidden="true"></span>
    <span v-if="interacting && formatValue" class="slider-preview" :style="{ left: `clamp(30px, ${ratio * 100}%, calc(100% - 30px))` }" aria-hidden="true">{{ formatValue(displayed) }}</span>
    <input ref="input" type="range" min="0" :max="maximum" :step="step" :value="displayed" :disabled="disabled" :aria-label="label" :aria-valuetext="formatValue?.(displayed)" @pointerdown="begin" @input="move" @change="finish" @blur="finish" @keydown.esc="cancelKey" />
  </div>
</template>

<style scoped>
.player-slider{position:relative;min-width:0;width:100%;height:20px;isolation:isolate;--slider-color:var(--text-secondary)}
.slider-rail{position:absolute;inset:50% 0 auto;height:4px;margin-top:-2px;border-radius:var(--radius-pill);background:var(--border-strong);overflow:hidden;pointer-events:none;transform-origin:center;transition:transform var(--motion-fast) var(--ease-standard)}
.slider-range{position:absolute;top:0;bottom:0;background:rgba(255,164,43,.45);border-radius:inherit;pointer-events:none;z-index:1}
.slider-range.is-active{background:rgba(30,215,96,.52)}
.slider-fill{display:block;width:100%;height:100%;border-radius:inherit;background:var(--slider-color);transform:scaleX(var(--slider-ratio));transform-origin:left center}
.slider-marker{position:absolute;top:50%;width:6px;height:10px;margin-top:-5px;transform:translateX(-50%);border-radius:2px;background:var(--warning);box-shadow:0 0 0 1px rgba(0,0,0,.6);pointer-events:none;z-index:2;transition:background-color var(--motion-fast) var(--ease-standard)}
.slider-marker.is-active{background:var(--primary)}
.player-slider>input{position:absolute;inset:0;z-index:1;appearance:none;-webkit-appearance:none;width:100%;height:100%;margin:0;padding:0;border:0;border-radius:var(--radius-pill);background:transparent;cursor:pointer;accent-color:var(--primary)}
.player-slider>input::-webkit-slider-runnable-track{height:4px;background:transparent}
.player-slider>input::-moz-range-track{height:4px;background:transparent;border:0}
.player-slider>input::-moz-range-progress{background:transparent}
.player-slider>input::-webkit-slider-thumb{appearance:none;-webkit-appearance:none;width:12px;height:12px;margin-top:-4px;border:0;border-radius:var(--radius-round);background:var(--text);opacity:0;transform:scale(.7);transition:opacity var(--motion-fast) var(--ease-standard),transform var(--motion-fast) var(--ease-standard)}
.player-slider>input::-moz-range-thumb{width:12px;height:12px;border:0;border-radius:var(--radius-round);background:var(--text);opacity:0;transform:scale(.7);transition:opacity var(--motion-fast) var(--ease-standard),transform var(--motion-fast) var(--ease-standard)}
.player-slider:hover,.player-slider:focus-within,.player-slider.is-interacting{--slider-color:var(--primary)}
.player-slider:hover .slider-rail,.player-slider:focus-within .slider-rail,.player-slider.is-interacting .slider-rail{transform:scaleY(1.5)}
.player-slider:hover>input::-webkit-slider-thumb,.player-slider:focus-within>input::-webkit-slider-thumb,.is-interacting>input::-webkit-slider-thumb{opacity:1;transform:scale(1)}
.player-slider:hover>input::-moz-range-thumb,.player-slider:focus-within>input::-moz-range-thumb,.is-interacting>input::-moz-range-thumb{opacity:1;transform:scale(1)}
.is-disabled{opacity:.4;pointer-events:none}.player-slider>input:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.slider-preview{position:absolute;bottom:calc(100% + 8px);transform:translateX(-50%);padding:6px 10px;min-width:48px;border:1px solid var(--line);border-radius:7px;background:var(--surface-overlay);box-shadow:0 4px 16px #0004;color:var(--text);font-size:11px;font-weight:600;font-variant-numeric:tabular-nums;line-height:1.4;text-align:center;white-space:nowrap;pointer-events:none;z-index:3}
@media(pointer:coarse){.player-slider{height:28px}.player-slider>input::-webkit-slider-thumb{opacity:1;transform:none}.player-slider>input::-moz-range-thumb{opacity:1;transform:none}}
</style>
