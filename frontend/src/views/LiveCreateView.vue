<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { liveService } from '../api';
import type { LiveInterfaceRes, LiveTagInterfaceRes } from '../api/live/interfaces';
import { isDemoMode } from '../config';
import AppIcon from '../components/AppIcon.vue';
import { useImageReveal } from '../composables/useImageReveal';

const tags = ref<LiveTagInterfaceRes[]>([]);
const created = ref<LiveInterfaceRes | null>(null);
const submitting = ref(false);
const error = ref('');
const form = reactive({
  liveTitle: '',
  coverUrl: '',
  tagId: '',
  location: '',
  longitude: '',
  latitude: '',
});
const { image: coverImage, ready: coverReady, failed: coverFailed, reveal: revealCover, fail: failCover } = useImageReveal(() => form.coverUrl.trim());
function dropCover(event: DragEvent) {
  if (submitting.value) return;
  if (event.dataTransfer?.files.length) { error.value = '本表单使用封面地址，不上传本地文件。请先取得可访问的图片地址。'; return; }
  const address = (event.dataTransfer?.getData('text/uri-list') || event.dataTransfer?.getData('text/plain') || '').split(/\r?\n/).find(value => /^https?:\/\//i.test(value));
  if (address) form.coverUrl = address;
}

async function loadTags() {
  if (isDemoMode) return;
  try {
    const response = await liveService.getLiveTagList();
    tags.value = Array.isArray(response.data) ? response.data : [];
  } catch {
    tags.value = [];
  }
}

async function submit() {
  if (!form.liveTitle.trim()) { error.value = '请填写直播标题'; return; }
  if (isDemoMode) { error.value = '当前为离线体验，无法创建直播间。'; return; }
  submitting.value = true;
  error.value = '';
  try {
    const response = await liveService.createLiveRoom({
      liveTitle: form.liveTitle.trim(),
      coverUrl: form.coverUrl.trim(),
      tagId: form.tagId,
      location: form.location.trim(),
      longitude: form.longitude,
      latitude: form.latitude,
    });
    created.value = response.data;
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '创建直播间失败';
  } finally {
    submitting.value = false;
  }
}

async function copyPushUrl() {
  if (!created.value?.pushUrl) return;
  try {
    await navigator.clipboard.writeText(created.value.pushUrl);
    error.value = '';
  } catch {
    error.value = '当前浏览器不支持自动复制，请手动选择推流地址。';
  }
}

onMounted(loadTags);
</script>

<template>
  <div class="live-create-page">
  <section class="page-heading">
    <div>
      <span class="eyebrow">GO LIVE</span>
      <h1>创建直播间</h1>
      <p>填写房间信息，拿到推流地址后即可开播。</p>
    </div>
    <RouterLink class="secondary-button" to="/live">返回直播列表</RouterLink>
  </section>

  <p v-if="error" class="error-panel">{{ error }}</p>

  <section v-if="created" class="live-created-card">
    <h2>{{ created.liveTitle }}</h2>
    <p class="soft-note">直播间已创建。{{ created.cssConfigured ? '将下方推流地址填入推流工具即可开播。' : '当前未配置腾讯云直播，推流地址为空，配置环境变量后重新创建即可生成。' }}</p>
    <div v-if="created.pushUrl" class="push-url">
      <code>{{ created.pushUrl }}</code>
      <button class="secondary-button" @click="copyPushUrl"><AppIcon name="Check" :size="15" />复制</button>
    </div>
    <div class="detail-actions">
      <RouterLink class="primary-button" :to="`/live/${created.id}`">前往直播间<AppIcon name="ArrowRight" :size="16" /></RouterLink>
      <button class="secondary-button" @click="created = null">再建一场</button>
    </div>
  </section>

  <form v-else class="live-create-form" @submit.prevent="submit">
    <fieldset :disabled="submitting" class="live-create-fields">
    <label>直播标题
      <input v-model="form.liveTitle" maxlength="100" placeholder="给这场直播起个名字" />
    </label>
    <label>封面地址
      <input v-model="form.coverUrl" placeholder="https://…（可留空）" />
    </label>
    <div class="live-cover-preview" @dragover.prevent @drop.prevent="dropCover"><img v-if="form.coverUrl.trim() && !coverFailed" ref="coverImage" :src="form.coverUrl.trim()" alt="待保存的直播封面预览" :class="{ 'is-ready': coverReady }" width="640" height="360" decoding="async" @load="revealCover" @error="failCover" /><span v-else><AppIcon name="Upload" :size="28" /><strong>{{ coverFailed ? '封面暂不可用' : '填写或拖入图片网址预览' }}</strong><small>使用可访问的封面地址，不上传本地文件</small></span></div>
    <fieldset class="live-tag-options"><legend>直播标签</legend><label><input v-model="form.tagId" type="radio" name="live-create-tag" value="" /><span>不选择</span></label><label v-for="tag in tags" :key="tag.id"><input v-model="form.tagId" type="radio" name="live-create-tag" :value="String(tag.id)" /><span>{{ tag.name }}</span></label></fieldset>
    <label>位置
      <input v-model="form.location" placeholder="例如：北京市朝阳区（可留空）" />
    </label>
    <div class="coordinate-row">
      <label>经度<input v-model="form.longitude" placeholder="116.397" /></label>
      <label>纬度<input v-model="form.latitude" placeholder="39.908" /></label>
    </div>
    <div class="editor-actions">
      <button class="primary-button" type="submit" :disabled="submitting"><AppIcon name="Mic" :size="17" />{{ submitting ? '创建中…' : '创建直播间' }}</button>
    </div>
    </fieldset>
  </form>
  </div>
</template>

<style scoped>
.live-create-page{display:grid;gap:26px;min-width:0}.live-create-page .page-heading{margin:0;gap:18px;flex-wrap:wrap}.live-create-page .page-heading h1{font-size:clamp(28px,3.5vw,42px);letter-spacing:-.04em}.live-create-form,.live-created-card{padding:28px;min-width:0;max-width:900px;background:var(--surface-elevated);border:1px solid var(--border-subtle);border-radius:var(--radius-panel)}.live-create-fields{display:grid;gap:22px;padding:0;margin:0;border:0;min-width:0}.live-create-fields>label,.coordinate-row>label{display:grid;gap:10px;font-size:12px;color:var(--muted)}.live-create-fields input:not([type=radio]){width:100%;min-width:0;padding:12px 14px;background:var(--input-bg);color:var(--text);border:1px solid var(--border-default);border-radius:var(--radius-control);font-size:13px;font-variant-numeric:tabular-nums}.live-cover-preview{display:grid;place-items:center;max-width:480px;width:100%;aspect-ratio:16/9;background:var(--input-bg);border:1px dashed var(--border-default);border-radius:var(--radius-md);overflow:hidden}.live-cover-preview img{width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity var(--motion-reveal)}.live-cover-preview img.is-ready{opacity:1}.live-cover-preview>span{display:flex;flex-direction:column;align-items:center;gap:12px;padding:18px;color:var(--muted);text-align:center}.live-cover-preview strong{font-size:13px}.live-cover-preview small{font-size:10px;line-height:1.8}.live-tag-options{display:flex;flex-wrap:wrap;gap:10px;min-width:0;padding:0;border:0}.live-tag-options legend{font-size:12px;color:var(--muted);margin-bottom:12px}.live-tag-options label{position:relative;display:flex;align-items:center;gap:7px;padding:9px 14px;border:1px solid var(--border-default);border-radius:var(--radius-pill);font-size:12px;cursor:pointer}.live-tag-options input{accent-color:var(--primary)}.live-tag-options label:has(input:checked){background:var(--input-bg);border-color:var(--primary)}.live-created-card h2{font-size:25px;overflow-wrap:anywhere}.live-created-card p{font-size:13px;line-height:1.9;color:var(--muted)}.live-create-page :is(input,button,a):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}.live-create-fields input:not([type=radio]):focus{border-color:var(--primary);box-shadow:0 0 0 3px var(--accent-soft)}.live-create-page .editor-actions{display:flex;flex-wrap:wrap;gap:12px}.live-create-page .detail-actions{display:flex;flex-wrap:wrap;gap:12px}.live-create-page .primary-button{scroll-margin-bottom:calc(var(--player) + 100px)}
.coordinate-row { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
.push-url { display: flex; align-items: center; gap: 12px; margin: 18px 0 6px; padding: 12px 14px; background: var(--input-bg); border: 1px solid var(--line); border-radius: 8px; }
.push-url code { flex: 1; min-width: 0; font-size: 11px; color: var(--text); word-break: break-all; }
@media (max-width: 720px) { .coordinate-row { grid-template-columns: 1fr; } .push-url { flex-direction: column; align-items: stretch; } }
@media(max-width:720px){.live-create-form,.live-created-card{padding:24px 18px}.live-create-fields input:not([type=radio]){font-size:16px}.live-create-page .detail-actions{gap:10px}}
@media(prefers-reduced-motion:reduce){.live-cover-preview img{transition:none}}
</style>
