<script setup lang="ts">
import { computed, onScopeDispose, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import AppIcon from './AppIcon.vue'
import ContentSkeleton from './ContentSkeleton.vue'
import { recommendations } from '../api/recommendations-client'
import type { OfficialPlaylist, OfficialStyleOption } from '../api/recommendations'
import { useAuthStore } from '../stores/auth'
import { usePlayerStore } from '../stores/player'
import type { OfficialPlaylistTrack } from '../api/recommendations'
import { albumsService } from '../api'

type PlaylistKind = 'daily' | 'radar' | 'style'

const auth = useAuthStore()
const player = usePlayerStore()
const starting = ref<number | null>(null)
const playbackError = ref('')
const kind = ref<PlaylistKind>('daily')
const styles = ref<OfficialStyleOption[]>([])
const categoryId = ref<number | null>(null)
const playlist = ref<OfficialPlaylist | null>(null)
const loading = ref(false)
const refreshing = ref(false)
const error = ref('')
const failedCovers = ref(new Set<string>())
let version = 0

const modes: Array<{ id: PlaylistKind; icon: string; label: string; eyebrow: string; copy: string; short: string }> = [
  { id: 'daily', icon: 'ListMusic', label: '每日推荐', short: '每日', eyebrow: '熟悉一点', copy: '从近期收听里延展，今天先听你可能喜欢的。' },
  { id: 'radar', icon: 'Compass', label: '私人雷达', short: '雷达', eyebrow: '探索一点', copy: '沿着相邻分类和未听声音，发现下一首。' },
  { id: 'style', icon: 'SlidersHorizontal', label: '风格歌单', short: '风格', eyebrow: '专注一点', copy: '锁定一个公开分类，安静地听完整的氛围。' },
]

const currentMode = computed(() => modes.find(item => item.id === kind.value) || modes[0])
const basisLabel = computed(() => ({ personal: '按你的公开收听', 'public-heat': '按公开热度', insufficient: '公开曲目不足' }[playlist.value?.basis || 'public-heat']))
const generatedLabel = computed(() => {
  if (!playlist.value?.generatedAt) return ''
  const date = new Date(playlist.value.generatedAt)
  return Number.isNaN(date.getTime()) ? '' : `更新于 ${date.toLocaleDateString('zh-CN', { month: 'short', day: 'numeric' })}`
})

async function load(refresh = false) {
  const current = ++version
  if (!auth.isAuthenticated) {
    playlist.value = null
    loading.value = false
    refreshing.value = false
    error.value = ''
    return
  }
  if (refresh) refreshing.value = true
  else { loading.value = true; playlist.value = null }
  error.value = ''
  try {
    if (kind.value === 'style' && !styles.value.length) {
      const options = await recommendations.styles()
      if (current !== version) return
      styles.value = options.data
      if (categoryId.value == null && options.data[0]) {
        categoryId.value = options.data[0].category3Id
        return
      }
    }
    if (kind.value === 'style' && categoryId.value == null) {
      playlist.value = null
      error.value = '暂无可选的公开风格分类'
      return
    }
    const response = refresh
      ? kind.value === 'daily' ? await recommendations.refreshDaily()
        : kind.value === 'radar' ? await recommendations.refreshRadar()
          : await recommendations.refreshStyle(categoryId.value!)
      : kind.value === 'daily' ? await recommendations.daily()
        : kind.value === 'radar' ? await recommendations.radar()
          : await recommendations.style(categoryId.value!)
    if (current !== version) return
    playlist.value = response.data
  } catch (failure) {
    if (current !== version) return
    if (!refresh) playlist.value = null
    error.value = failure instanceof Error ? failure.message : '官方推荐暂时无法加载'
  } finally {
    if (current === version) { loading.value = false; refreshing.value = false }
  }
}

function selectKind(next: PlaylistKind) { kind.value = next }
function isCurrent(track: OfficialPlaylistTrack) { return String(player.chapter?.id) === String(track.trackId) && String(player.album?.id) === String(track.albumId) }
async function play(track: OfficialPlaylistTrack) {
  if (starting.value !== null || player.loading) return
  const session = auth.sessionRevision
  starting.value = track.trackId
  playbackError.value = ''
  try {
    if (isCurrent(track)) { await player.toggle(); return }
    const { data } = await albumsService.getTrackDetail(track.trackId)
    if (session !== auth.sessionRevision) return
    if (data.albumId !== track.albumId || data.trackId !== track.trackId) throw new Error('曲目资料已变化，请重新读取推荐。')
    if (!data.playable) throw new Error(data.accessLabel || '这首声音暂不可播放。')
    await player.playAlbum({ id: data.albumId, title: data.albumTitle, cover: data.albumCoverUrl || '', description: data.albumIntro || '', creator: '', category: track.categoryName, count: 0, demo: false }, [{ id: data.trackId, title: data.trackTitle, duration: data.mediaDuration || 0, locked: !data.playable }])
  } catch (failure) { if (session === auth.sessionRevision) playbackError.value = failure instanceof Error ? failure.message : '播放暂时无法开始。' }
  finally { starting.value = null }
}
function markFailed(url?: string | null) { if (url) failedCovers.value.add(url) }
watch([kind, () => kind.value === 'style' ? categoryId.value : null, () => auth.isAuthenticated, () => auth.sessionRevision], () => { void load(false) }, { immediate: true })
onScopeDispose(() => { version++ })
</script>

<template>
  <section v-if="auth.isAuthenticated" class="official-playlists" aria-labelledby="official-playlist-title">
    <header class="recommendation-heading">
      <div class="recommendation-heading-copy">
      <span class="recommendation-kicker">官方推荐</span>
        <h2 id="official-playlist-title">今天，听哪一种自己？</h2>
        <p>三种推荐方式各自有清晰目的，只使用公开且可播放的声音。</p>
      </div>
      <span v-if="playlist" class="recommendation-count"><AppIcon name="Headphones" :size="15" />{{ playlist.tracks.length }} 首声音</span>
    </header>

    <nav class="mode-grid" aria-label="官方推荐类型">
      <button v-for="mode in modes" :key="mode.id" class="mode-card" :class="[`mode-${mode.id}`, { 'is-active': kind === mode.id }]" :aria-pressed="kind === mode.id" @click="selectKind(mode.id)">
        <span class="mode-icon"><AppIcon :name="mode.icon" :size="18" /></span>
        <span class="mode-copy"><small>{{ mode.eyebrow }}</small><strong>{{ mode.label }}</strong><em>{{ mode.copy }}</em></span>
        <AppIcon name="ArrowUpRight" class="mode-arrow" :size="16" />
      </button>
    </nav>

    <div v-if="kind === 'style'" class="style-picker">
      <div><span class="picker-label">当前风格</span><strong>从一个具体分类开始</strong></div>
      <select v-model.number="categoryId" :disabled="!styles.length" aria-label="选择风格分类">
        <option v-for="item in styles" :key="item.category3Id" :value="item.category3Id">{{ item.category1Name }} / {{ item.name }}</option>
      </select>
    </div>

    <ContentSkeleton v-if="loading" variant="rows" label="正在整理官方推荐" />
    <div v-else-if="error && !playlist" class="playlist-state"><strong>推荐暂时没有生成</strong><p>{{ error }}</p><button @click="load(false)">重新加载</button></div>
    <div v-else-if="playlist" class="playlist-stage" :class="`stage-${kind}`">
      <div class="stage-intro">
        <div class="stage-art" aria-hidden="true"><AppIcon :name="currentMode.icon" :size="30" /><span>{{ currentMode.short }}</span></div>
        <div class="stage-copy"><span>{{ currentMode.eyebrow }} · {{ generatedLabel }}</span><h3>{{ playlist.title }}</h3><p>{{ playlist.explanation }}</p></div>
        <button class="refresh-button" :disabled="!playlist.refreshAvailable || refreshing" @click="load(true)">{{ refreshing ? '正在换一批' : playlist.refreshAvailable ? '换一批' : '本周期已换过' }}</button>
      </div>
      <div class="stage-meta"><span>{{ basisLabel }}</span><i></i><span>{{ playlist.tracks.length }} 首公开声音</span><i></i><span>仅展示可播放内容</span></div>
      <p v-if="error" class="playlist-inline-error">{{ error }}</p>
      <p v-if="playbackError" class="playlist-inline-error" role="alert">{{ playbackError }}</p>
      <p class="memory-note">{{ playlist.basis === 'personal' ? `本次依据你的公开收听记录整理，参考了 ${playlist.examinedListens} 条记录。` : '当前按公开内容与热度整理，不代表已识别你的个人偏好。' }} 当前播放、会话里的表达与阶段性偏好由公开资料助手结合上下文解释。</p>
      <ol v-if="playlist.tracks.length" class="track-list">
        <li v-for="track in playlist.tracks" :key="track.trackId" class="track-row" :class="{ 'is-playing': isCurrent(track) && player.playing }">
          <button class="track-rank" :disabled="starting !== null || player.loading" :aria-label="`${isCurrent(track) && player.playing ? '暂停' : '播放'} ${track.title}`" @click="play(track)"><span>{{ String(track.rank).padStart(2, '0') }}</span><AppIcon :name="isCurrent(track) && player.playing ? 'Pause' : 'Play'" :size="17" /></button>
          <RouterLink :to="track.path" class="track-link">
            <img v-if="track.coverUrl && !failedCovers.has(track.coverUrl)" :src="track.coverUrl" :alt="track.title" width="52" height="52" loading="lazy" @error="markFailed(track.coverUrl)" />
            <span v-else class="cover-fallback" aria-hidden="true"><AppIcon name="Headphones" :size="17" /></span>
            <span class="track-copy"><b>{{ track.title }}</b><small>{{ track.albumTitle }}</small></span>
          </RouterLink>
          <span class="track-reason">{{ track.reason }}</span>
          <AppIcon name="ChevronRight" class="track-chevron" :size="16" />
        </li>
      </ol>
      <p v-else class="playlist-empty">这一范围没有可推荐的公开免费声音。</p>
    </div>
  </section>
</template>

<style scoped>
.official-playlists { display:flex; flex-direction:column; gap:22px; min-width:0; padding:28px; border:1px solid var(--border-subtle); border-radius:var(--radius-panel); background:var(--surface-base); box-shadow:var(--shadow-card) }
.recommendation-heading { display:flex; align-items:flex-end; justify-content:space-between; gap:20px }
.recommendation-heading-copy { min-width:0 }
.recommendation-kicker,.picker-label { display:block; color:var(--subdued); font-size:11px; font-weight:650; letter-spacing:.04em }
.recommendation-heading h2 { margin-top:9px; font-size:clamp(24px,3vw,34px); letter-spacing:-.045em; line-height:1.1 }
.recommendation-heading p { margin-top:9px; color:var(--muted); font-size:13px; line-height:1.7 }
.recommendation-count { display:inline-flex; align-items:center; gap:7px; flex-shrink:0; color:var(--muted); font-size:12px }
.mode-grid { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:10px }
.mode-card { display:flex; align-items:flex-start; gap:12px; min-width:0; min-height:126px; padding:16px; border:1px solid var(--border-subtle); border-radius:16px; background:var(--surface-elevated); color:var(--text); text-align:left; transition:background-color var(--motion-hover),border-color var(--motion-hover),transform var(--motion-press) }
.mode-card:hover { background:var(--surface-hover); border-color:var(--border-default) }
.mode-card:active { transform:scale(.985) }
.mode-card.is-active { border-color:color-mix(in srgb,var(--primary) 35%,var(--border-default)); }
.mode-daily { background:radial-gradient(ellipse at 0 0,#234d3238,transparent 85%),var(--surface-elevated) }
.mode-radar { background:radial-gradient(ellipse at 0 0,#28545a38,transparent 85%),var(--surface-elevated) }
.mode-style { background:radial-gradient(ellipse at 0 0,#66513130,transparent 85%),var(--surface-elevated) }
.mode-icon { display:grid; place-items:center; width:34px; height:34px; flex:0 0 34px; border-radius:11px; background:var(--surface-hover); color:var(--muted) }
.mode-card.is-active .mode-icon { background:var(--surface-hover); color:var(--primary) }
.mode-copy { display:flex; flex-direction:column; min-width:0; gap:4px }
.mode-copy small { color:var(--subdued); font-size:10px }
.mode-copy strong { font-size:15px; font-weight:700 }
.mode-copy em { color:var(--muted); font-size:11px; font-style:normal; line-height:1.55 }
.mode-arrow { margin-left:auto; flex:0 0 auto; color:var(--subdued); transition:transform var(--motion-hover),color var(--motion-hover) }
.mode-card:hover .mode-arrow,.mode-card.is-active .mode-arrow { transform:translate(2px,-2px); color:var(--text) }
.style-picker { display:flex; align-items:center; justify-content:space-between; gap:16px; padding:14px 16px; border-radius:14px; background:var(--surface-elevated) }
.style-picker strong { display:block; margin-top:4px; font-size:13px }
.style-picker select { min-width:210px; min-height:38px; padding:0 12px; border:1px solid var(--border-default); border-radius:10px; background:var(--input-bg); color:var(--text); font-size:12px }
.playlist-stage { display:flex; flex-direction:column; gap:14px; overflow:hidden; padding:20px; border-radius:18px; background:var(--canvas); border:1px solid var(--border-subtle) }
.stage-daily{background:radial-gradient(ellipse at 0 0,#234d322b,transparent 65%),var(--surface-base)}.stage-radar{background:radial-gradient(ellipse at 0 0,#28545a2b,transparent 65%),var(--surface-base)}.stage-style{background:radial-gradient(ellipse at 0 0,#66513126,transparent 65%),var(--surface-base)}
.memory-note{color:var(--muted);font-size:11px;line-height:1.8;margin:0}
.stage-intro { display:grid; grid-template-columns:82px minmax(0,1fr) auto; align-items:center; gap:16px }
.stage-art { display:flex; flex-direction:column; align-items:center; justify-content:center; gap:5px; width:82px; height:82px; flex-shrink:0; overflow:hidden; border-radius:16px; background:var(--surface-hover); color:var(--text) }
.stage-art span { color:var(--muted); font-size:10px; line-height:1 }
.stage-radar .stage-art { background:var(--surface-hover); color:var(--text) }
.stage-style .stage-art { background:var(--surface-hover); color:var(--text) }
.stage-copy { min-width:0 }
.stage-copy>span { color:var(--subdued); font-size:10px; letter-spacing:.06em }
.stage-copy h3 { margin-top:5px; font-size:22px; letter-spacing:-.035em }
.stage-copy p { margin-top:5px; color:var(--muted); font-size:12px; line-height:1.6 }
.refresh-button,.playlist-state button { min-height:34px; padding:0 14px; border:1px solid var(--border-default); border-radius:var(--radius-pill); background:var(--surface-elevated); color:var(--text); font-size:12px; white-space:nowrap }
.refresh-button:disabled { color:var(--subdued) }
.stage-meta { display:flex; align-items:center; gap:9px; color:var(--subdued); font-size:11px }
.stage-meta i { width:3px; height:3px; border-radius:50%; background:var(--border-default) }
.track-list { display:flex; flex-direction:column; gap:2px; margin:0; padding:0; list-style:none }
.track-row { display:grid; grid-template-columns:28px minmax(0,1fr) minmax(82px,auto) 18px; align-items:center; gap:10px; min-height:68px; padding:7px 8px; border-top:1px solid var(--border-subtle) }
.track-row:hover,.track-row:focus-within { background:var(--surface-hover); border-radius:10px }
.track-rank { position:relative;display:grid;place-items:center;width:28px;height:36px;background:transparent;color:var(--subdued);font-variant-numeric:tabular-nums;font-size:11px }
.track-rank span,.track-rank svg{grid-area:1/1;transition:opacity 180ms var(--ease-standard),transform 180ms var(--ease-out-expo)}.track-rank svg{opacity:0;transform:translate3d(0,3px,0);color:var(--text)}.track-row:is(:hover,:focus-within,.is-playing) .track-rank svg{opacity:1;transform:translate3d(0,0,0)}.track-row:is(:hover,:focus-within,.is-playing) .track-rank span{opacity:0}.is-playing .track-copy b,.is-playing .track-rank svg{color:var(--primary)}
.track-link { display:flex; align-items:center; gap:12px; min-width:0; color:var(--text) }
.track-link img,.cover-fallback { width:52px; height:52px; flex:0 0 52px; border-radius:9px; object-fit:cover; background:var(--surface-hover) }
.cover-fallback { display:grid; place-items:center; color:var(--subdued) }
.track-copy { min-width:0 }
.track-copy b,.track-copy small { display:block; overflow:hidden; text-overflow:ellipsis; white-space:nowrap }
.track-copy b { font-size:13px; font-weight:650 }
.track-copy small { margin-top:4px; color:var(--muted); font-size:11px }
.track-reason { overflow:hidden; color:var(--subdued); font-size:10px; text-align:right; text-overflow:ellipsis; white-space:nowrap }
.track-chevron { color:var(--subdued) }
.playlist-state { display:flex; flex-direction:column; align-items:flex-start; gap:8px; padding:20px; border-radius:14px; background:var(--surface-elevated) }
.playlist-state strong { font-size:15px }
.playlist-state p,.playlist-empty,.playlist-inline-error { color:var(--muted); font-size:12px; line-height:1.6 }
.playlist-inline-error { color:#d7b0a2 }
.official-playlists :is(button,a,select):focus-visible { outline:2px solid var(--focus-ring); outline-offset:3px }
@media(max-width:860px) { .mode-grid { grid-template-columns:repeat(3,minmax(0,1fr)) } .mode-card { min-height:0 } }
@media(max-width:640px) { .official-playlists { gap:16px; padding:20px 16px } .recommendation-heading { align-items:flex-start; flex-direction:row; gap:10px } .recommendation-heading h2 { font-size:24px } .recommendation-count { font-size:11px } .mode-grid { gap:6px } .mode-card { min-height:72px; align-items:center; flex-direction:column; justify-content:center; gap:6px; padding:8px 4px; text-align:center } .mode-icon { width:27px; height:27px; flex-basis:27px; border-radius:9px } .mode-icon :deep(svg) { width:15px; height:15px } .mode-copy { align-items:center; gap:0 } .mode-copy small,.mode-copy em,.mode-arrow { display:none } .mode-copy strong { font-size:11px; white-space:nowrap } .style-picker { align-items:flex-start; flex-direction:column } .style-picker select { width:100% } .stage-intro { display:grid; grid-template-columns:52px minmax(0,1fr) auto; align-items:center; gap:10px } .stage-art { width:52px; height:52px; gap:2px; border-radius:12px } .stage-art :deep(svg) { width:21px; height:21px } .stage-art span { font-size:9px } .stage-copy h3 { font-size:17px } .stage-copy p { font-size:11px; line-height:1.45 } .stage-copy>span { font-size:9px } .refresh-button { min-height:32px; padding-inline:10px; font-size:11px } .playlist-stage { padding:14px 12px } .stage-meta { flex-wrap:wrap; gap:6px; font-size:10px } .track-row { grid-template-columns:22px minmax(0,1fr) 16px; gap:7px; min-height:62px; padding:6px 4px } .track-link { gap:8px } .track-link img,.cover-fallback { width:44px; height:44px; flex-basis:44px } .track-copy b { font-size:12px } .track-copy small { font-size:10px } .track-reason { display:none } }
@container main-canvas (max-width:700px){.mode-card{min-height:0;padding:12px;gap:8px}.mode-copy em,.mode-arrow{display:none}.track-reason{display:none}.track-row{grid-template-columns:28px minmax(0,1fr) 18px}.stage-intro{grid-template-columns:52px minmax(0,1fr)}.stage-art{width:52px;height:52px}.refresh-button{grid-column:2;justify-self:start}}
@media(hover:none){.track-rank span{opacity:0}.track-rank svg{opacity:1;transform:none}}
@media(prefers-reduced-motion:reduce) { .mode-card,.mode-arrow,.track-rank span,.track-rank svg { transition:none } .mode-card:active { transform:none } }
</style>
