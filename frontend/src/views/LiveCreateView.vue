<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { liveService } from '../api';
import type { LiveInterfaceRes, LiveTagInterfaceRes } from '../api/live/interfaces';
import { isDemoMode } from '../config';
import AppIcon from '../components/AppIcon.vue';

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
  <section class="page-heading">
    <div>
      <span class="eyebrow">GO LIVE</span>
      <h1>创建直播间</h1>
      <p>填写房间信息，拿到推流地址后即可开播。</p>
    </div>
    <RouterLink class="secondary-button" to="/live">返回直播列表</RouterLink>
  </section>

  <p v-if="error" class="error-panel">{{ error }}</p>

  <section v-if="created" class="settings-panel">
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

  <form v-else class="editor-panel" @submit.prevent="submit">
    <label>直播标题
      <input v-model="form.liveTitle" maxlength="100" placeholder="给这场直播起个名字" />
    </label>
    <label>封面地址
      <input v-model="form.coverUrl" placeholder="https://…（可留空）" />
    </label>
    <label>直播标签
      <select v-model="form.tagId">
        <option value="">不选择</option>
        <option v-for="tag in tags" :key="tag.id" :value="String(tag.id)">{{ tag.name }}</option>
      </select>
    </label>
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
  </form>
</template>

<style scoped>
.coordinate-row { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
.push-url { display: flex; align-items: center; gap: 12px; margin: 18px 0 6px; padding: 12px 14px; background: var(--input-bg); border: 1px solid var(--line); border-radius: 8px; }
.push-url code { flex: 1; min-width: 0; font-size: 11px; color: var(--text); word-break: break-all; }
@media (max-width: 720px) { .coordinate-row { grid-template-columns: 1fr; } .push-url { flex-direction: column; align-items: stretch; } }
</style>
