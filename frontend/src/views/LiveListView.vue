<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { liveService } from '../api';
import type { LiveInterfaceRes, LiveScheduleInterfaceRes, LiveTagInterfaceRes } from '../api/live/interfaces';
import { isDemoMode } from '../config';
import AppIcon from '../components/AppIcon.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';

const rooms = ref<LiveInterfaceRes[]>([]);
const tags = ref<LiveTagInterfaceRes[]>([]);
const schedule = ref<LiveScheduleInterfaceRes[]>([]);
const loading = ref(false);
const error = ref('');
const activeTag = ref('all');
const failedCovers = reactive(new Set<string>());

const cssConfigured = computed(() => rooms.value.some(room => room.cssConfigured));
const visibleRooms = computed(() => activeTag.value === 'all'
  ? rooms.value
  : rooms.value.filter(room => String(room.tagId) === activeTag.value));

function tagName(tagId: string) {
  return tags.value.find(tag => String(tag.id) === String(tagId))?.name || '直播';
}

function scheduleTime(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '';
  return new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit', hour12: false }).format(date);
}

function scheduleStatus(status?: string) {
  if (status === '1') return '直播中';
  if (status === '2') return '已结束';
  return '待开播';
}

async function load() {
  if (isDemoMode) { error.value = '当前为离线体验，直播服务尚未连接。'; return; }
  loading.value = true;
  error.value = '';
  try {
    const [roomResponse, tagResponse] = await Promise.all([
      liveService.getLiveList(),
      liveService.getLiveTagList(),
    ]);
    rooms.value = Array.isArray(roomResponse.data) ? roomResponse.data : [];
    tags.value = Array.isArray(tagResponse.data) ? tagResponse.data : [];
    try {
      const scheduleResponse = await liveService.getTodaySchedule();
      schedule.value = Array.isArray(scheduleResponse.data) ? scheduleResponse.data : [];
    } catch {
      schedule.value = [];
    }
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '直播列表暂时无法加载';
  } finally {
    loading.value = false;
  }
}

onMounted(load);
</script>

<template>
  <div class="live-directory-page">
  <section class="live-directory-hero">
    <div>
      <span class="eyebrow">LIVE, TOGETHER</span>
      <h1>直播电台</h1>
      <p>和主播一起，把故事说到正在发生。</p>
    </div>
    <RouterLink class="primary-button" to="/live/create"><AppIcon name="Mic" :size="17" />创建直播间</RouterLink>
  </section>

  <p v-if="!loading && rooms.length && !cssConfigured" class="soft-note library-note">腾讯云直播推拉流尚未配置，直播间可以创建但暂时无法播放。配置 LIVE_SECRET_ID、LIVE_SECRET_KEY、LIVE_PUSH_DOMAIN、LIVE_PUSH_KEY 后生效。</p>
  <p v-if="error" class="error-panel">{{ error }}</p>

  <section v-if="!loading && schedule.length" class="schedule-strip" aria-labelledby="schedule-title">
    <header>
      <div>
        <span class="eyebrow">TODAY'S LINEUP</span>
        <h2 id="schedule-title">今日排班</h2>
      </div>
      <span class="quiet-tag">按开播时间排序</span>
    </header>
    <div class="schedule-list">
      <RouterLink v-for="item in schedule" :key="item.roomId" :to="`/live/${item.roomId}`" class="schedule-item">
        <time>{{ scheduleTime(item.startTime) }}</time>
        <span class="schedule-line" aria-hidden="true"></span>
        <span class="schedule-copy">
          <strong>{{ item.liveTitle }}</strong>
          <small>{{ item.hostNickname || '主播' }} · {{ scheduleStatus(item.status) }}</small>
        </span>
        <AppIcon name="ChevronRight" :size="14" />
      </RouterLink>
    </div>
  </section>

  <ContentSkeleton v-if="loading" variant="cards" :count="4" label="正在读取直播间" />

  <template v-else-if="rooms.length">
    <nav class="live-directory-tags" aria-label="直播标签">
      <button :aria-pressed="activeTag === 'all'" @click="activeTag = 'all'">全部</button>
      <button v-for="tag in tags" :key="tag.id" :aria-pressed="activeTag === String(tag.id)" @click="activeTag = String(tag.id)">{{ tag.name }}</button>
    </nav>
    <div class="browse-grid live-grid">
      <component
        :is="room.playable ? 'RouterLink' : 'div'"
        v-for="room in visibleRooms"
        :key="room.id"
        :to="room.playable ? `/live/${room.id}` : undefined"
        class="live-card"
        :class="{ muted: !room.playable }"
      >
        <div class="live-cover">
          <img v-if="room.coverUrl && !failedCovers.has(room.coverUrl)" :src="room.coverUrl" :alt="room.liveTitle" width="640" height="360" loading="lazy" decoding="async" @error="failedCovers.add(room.coverUrl)" />
          <span v-else class="live-cover-placeholder">{{ room.liveTitle }}</span>
          <span v-if="room.playable" class="live-badge"><i></i>直播中</span>
          <span v-else class="live-badge off">{{ room.cssConfigured ? room.status === '2' ? '直播已结束' : '暂未开播' : '推流未配置' }}</span>
          <span v-if="room.playable" class="live-eq" aria-hidden="true"><b></b><b></b><b></b></span>
        </div>
        <div class="live-body">
          <h3 class="live-title">{{ room.liveTitle }}</h3>
          <p class="live-meta"><span>{{ tagName(room.tagId) }}</span><span>·</span><span>{{ room.viewCount }} 人次</span></p>
          <p class="live-host"><span class="live-avatar"><AppIcon name="User" :size="11" /></span>{{ room.hostNickname || '主播' }}</p>
        </div>
      </component>
    </div>
  </template>

  <section v-else-if="!error" class="empty-state">
    <AppIcon name="Radio" :size="42" />
    <h2>还没有正在进行的直播</h2>
    <p>创建一场直播，或稍后再来看看。</p>
    <RouterLink class="primary-button" to="/live/create">创建直播间<AppIcon name="ArrowRight" :size="16" /></RouterLink>
  </section>
  </div>
</template>

<style scoped>
.live-directory-page{display:grid;gap:26px;min-width:0;font-variant-numeric:tabular-nums}.live-directory-hero{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:24px;padding:32px;border-radius:var(--radius-panel);background:radial-gradient(ellipse at 90% 0,var(--surface-hover),transparent 70%),var(--input-bg)}.live-directory-hero>div{min-width:0}.live-directory-hero h1{font-size:clamp(28px,3.5vw,42px);letter-spacing:-.04em;margin:12px 0}.live-directory-hero p{font-size:13px;color:var(--muted);line-height:1.8}.live-directory-tags{display:flex;flex-wrap:wrap;gap:8px;min-width:0}.live-directory-tags button{padding:9px 16px;border-radius:var(--radius-pill);background:var(--surface-elevated);color:var(--muted);font-size:12px;white-space:nowrap}.live-directory-tags button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text)}
.live-grid { grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 24px 20px; }
.live-card { display: block; min-width: 0; background: var(--surface-elevated); border: 1px solid var(--border-subtle); border-radius: var(--radius-panel); overflow: hidden; transition: background-color var(--motion-hover) var(--ease-standard); }
.live-card:hover { background: var(--surface-hover); }
.live-card.muted { cursor: not-allowed; }
.live-card.muted:hover { background: var(--surface-elevated); }
.live-cover { position: relative; aspect-ratio: 16 / 9; background: var(--input-bg); overflow: hidden; }
.live-cover img { width: 100%; height: 100%; object-fit: cover; }
.live-cover-placeholder { display: flex; align-items: center; justify-content: center; height: 100%; padding: 18px; font-size: 13px; color: var(--muted); }
.live-badge { position: absolute; left: 10px; top: 10px; display: inline-flex; align-items: center; gap: 5px; padding: 4px 9px; border-radius: 20px; background: var(--live); color: #fff; font-size: 9px; font-weight: 600; letter-spacing: .05em; }
.live-badge i { width: 5px; height: 5px; border-radius: 50%; background: #fff; animation: livePulse 1.6s ease-in-out infinite; }
.live-badge.off { background: var(--raised); border: 1px solid var(--line); color: var(--muted); }
@keyframes livePulse { 0%,100% { opacity: 1; } 50% { opacity: .35; } }
.live-eq { position: absolute; right: 10px; bottom: 10px; display: flex; align-items: flex-end; gap: 2px; height: 12px; }
.live-eq b { width: 2px; background: var(--primary); border-radius: 1px; animation: eq 1.1s ease-in-out infinite; }
.live-eq b:nth-child(1) { height: 6px; animation-delay: 0s; }
.live-eq b:nth-child(2) { height: 11px; animation-delay: .18s; }
.live-eq b:nth-child(3) { height: 8px; animation-delay: .36s; }
@keyframes eq { 0%,100% { transform: scaleY(.5); } 50% { transform: scaleY(1); } }
.live-body { padding: 13px 14px 15px; }
.live-title { font-size: 13px; font-weight: 600; line-height: 1.6; color: var(--text); display: -webkit-box; -webkit-line-clamp: 1; -webkit-box-orient: vertical; overflow: hidden; }
.live-meta { display: flex; gap: 6px; margin-top: 6px; font-size: 11px; color: var(--muted); }
.live-host { display: flex; align-items: center; gap: 6px; margin-top: 9px; font-size: 10px; color: var(--muted); }
.live-avatar { display: inline-flex; align-items: center; justify-content: center; width: 18px; height: 18px; border-radius: 50%; background: var(--accent-soft); color: var(--primary); }
.schedule-strip { margin: 0 0 28px; padding: 22px 24px; background: var(--surface); border: 1px solid var(--line); border-radius: 14px; }
.schedule-strip header { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; margin-bottom: 17px; }
.schedule-strip h2 { margin-top: 5px; font-size: 18px; }
.schedule-list { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px 18px; }
.schedule-item { display: flex; align-items: center; gap: 10px; min-width: 0; padding: 11px 12px; border-radius: 9px; background: var(--input-bg); border: 1px solid var(--line); transition: background-color var(--motion-hover) var(--ease-standard); }
.schedule-item:hover { background: var(--raised); border-color: var(--accent-line); }
.schedule-item time { flex-shrink: 0; color: var(--primary); font-size: 11px; font-variant-numeric: tabular-nums; }
.schedule-line { width: 1px; height: 24px; background: var(--line); }
.schedule-copy { flex: 1; min-width: 0; }
.schedule-copy strong, .schedule-copy small { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.schedule-copy strong { color: var(--text); font-size: 11px; font-weight: 600; }
.schedule-copy small { margin-top: 4px; color: var(--muted); font-size: 9px; }
.schedule-item > svg { flex-shrink: 0; color: var(--muted); }
@media (max-width: 1200px) { .live-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
@media (max-width: 1000px) { .schedule-list { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 720px) { .live-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 20px 13px; } .schedule-strip { padding: 18px 15px; } .schedule-list { grid-template-columns: 1fr; } }
.live-directory-page :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:720px){.live-directory-hero{padding:24px 18px}.live-directory-tags{flex-wrap:nowrap;overflow-x:auto;max-width:100%;padding-bottom:6px}.live-meta{flex-wrap:wrap}.live-body{padding:12px}.live-badge{font-size:9px;padding:4px 7px}}
@media(prefers-reduced-motion:reduce){.live-card,.schedule-item{transition:none}.live-badge i,.live-eq b{animation:none}}
</style>
