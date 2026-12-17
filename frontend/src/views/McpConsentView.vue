<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '../components/AppIcon.vue';
import { user } from '../api';
import { useAuthStore } from '../stores/auth';

const route = useRoute();
const router = useRouter();
const auth = useAuthStore();
const loading = ref(true);
const submitting = ref(false);
const error = ref('');
const clientId = ref('');
const requested = ref<string[]>([]);
const selected = ref<string[]>([]);
type Profile = 'public' | 'listener' | 'library' | 'creator';
const profiles: { id: Profile; label: string }[] = [
  { id: 'public', label: '公开' },
  { id: 'listener', label: '收听' },
  { id: 'library', label: '资料库' },
  { id: 'creator', label: '创作' }
];
const profileScopes: Record<Profile, string[]> = {
  public: ['catalog:read', 'lyrics:read_published', 'community:read_public'],
  listener: ['catalog:read', 'lyrics:read_published', 'community:read_public', 'recommendations:personalize', 'library:read_self', 'history:read_self', 'playback:read_self', 'profile:read_self', 'assistant:messages_read'],
  library: ['catalog:read', 'lyrics:read_published', 'community:read_public', 'recommendations:personalize', 'library:read_self', 'history:read_self', 'playback:read_self', 'profile:read_self', 'assistant:messages_read', 'library:write', 'community:write', 'playback:write_self'],
  creator: ['catalog:read', 'lyrics:read_published', 'community:read_public', 'recommendations:personalize', 'library:read_self', 'history:read_self', 'playback:read_self', 'profile:read_self', 'assistant:messages_read', 'library:write', 'community:write', 'playback:write_self', 'creator:read_own']
};
const manualScopes = new Set(['recommendations:refresh', 'assistant:history_delete', 'creator:metadata_write', 'creator:subtitle_submit']);
const activeProfile = ref<Profile>('public');
function applyProfile(profile: Profile) {
  activeProfile.value = profile;
  const allowed = new Set(profileScopes[profile]);
  selected.value = requested.value.filter(scope => allowed.has(scope) && !manualScopes.has(scope));
}
const labels: Record<string, string> = {
  'catalog:read': '公开目录、榜单和创作者',
  'lyrics:read_published': '当前已发布字幕',
  'recommendations:personalize': '我的每日推荐、私人雷达和风格歌单',
  'library:read_self': '我的书架、收藏和订阅',
  'history:read_self': '我的收听摘要、最近播放和 AI 会话列表',
  'community:read_public': '公开评论和回复，不包含点赞状态',
  'playback:read_self': '我在公开曲目上的播放进度',
  'profile:read_self': '我的昵称、头像、简介和公开计数',
  'assistant:messages_read': '我的指定 AI 会话正文，不含内部检索载荷',
  'library:write': '在我确认后修改收藏、订阅或书架中的一项',
  'community:write': '在我确认后发表、点赞或删除我的一条评论',
  'playback:write_self': '在我确认后保存一条公开曲目的播放进度',
  'assistant:history_delete': '在我确认后删除一个 AI 会话，且不可恢复',
  'recommendations:refresh': '在我确认后替换一组当日推荐',
  'creator:read_own': '我的专辑、声音草稿和我提交的字幕状态',
  'creator:metadata_write': '在我确认后修改我拥有内容的标题或简介',
  'creator:subtitle_submit': '在我确认后提交一份待审核字幕，不会自动发布'
};
const requestId = computed(() => typeof route.query.request === 'string' ? route.query.request : '');
const loginTarget = computed(() => `/login?redirect=${encodeURIComponent(route.fullPath)}`);

onMounted(async () => {
  await auth.initialize();
  if (!requestId.value) { error.value = '授权请求无效。'; loading.value = false; return; }
  if (!auth.isAuthenticated) { loading.value = false; return; }
  try {
    const result = await user.getMcpConsent(requestId.value);
    clientId.value = result.data.clientId;
    requested.value = result.data.requestedScopes;
    applyProfile(profiles.find(profile => profileScopes[profile.id].some(scope => result.data.requestedScopes.includes(scope)))?.id ?? 'public');
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '无法读取授权请求。'; }
  finally { loading.value = false; }
});

function toggle(scope: string) {
  selected.value = selected.value.includes(scope) ? selected.value.filter(item => item !== scope) : [...selected.value, scope];
}

async function approve() {
  if (!requestId.value || !selected.value.length || submitting.value) return;
  submitting.value = true; error.value = '';
  try {
    const result = await user.approveMcpConsent(requestId.value, selected.value);
    const target = new URL(result.data.redirect, window.location.origin);
    if (!['https:', 'http:'].includes(target.protocol)) throw new Error('回调地址无效。');
    window.location.assign(target.href);
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '授权未完成。'; submitting.value = false; }
}
</script>

<template>
  <main class="mcp-consent">
    <section>
      <span class="eyebrow">MCP ACCESS</span>
      <h1>授权 AI 工具读取恋上听书</h1>
      <p>此连接不能处理余额、订单、支付、会员、购买或退款，也不能审核、上传或发布内容。</p>
      <p v-if="loading">正在读取授权请求…</p>
      <p v-else-if="!auth.isAuthenticated">请先登录当前恋上听书账号，再选择授权范围。</p>
      <template v-else-if="!error">
        <p>申请方：{{ clientId }}</p>
        <div class="profiles">
          <button v-for="profile in profiles" :key="profile.id" type="button" :class="{ active: activeProfile === profile.id }" @click="applyProfile(profile.id)">{{ profile.label }}</button>
        </div>
        <p>选择配置只会显示对应工具。推荐刷新、会话删除和创作者写入不会自动勾选。</p>
        <label v-for="scope in requested" :key="scope"><input type="checkbox" :checked="selected.includes(scope)" @change="toggle(scope)" />{{ labels[scope] || scope }}</label>
        <button type="button" :disabled="!selected.length || submitting" @click="approve">{{ submitting ? '正在授权…' : '同意所选权限' }}</button>
      </template>
      <p v-if="error">{{ error }}</p>
      <RouterLink v-if="!auth.isAuthenticated" :to="loginTarget"><AppIcon name="ArrowRight" :size="16" />前往登录</RouterLink>
      <RouterLink to="/mcp/connections">管理已连接的工具</RouterLink>
      <button type="button" @click="router.back()">取消</button>
    </section>
  </main>
</template>

<style scoped>
.mcp-consent { min-height: 100%; display: grid; place-items: center; padding: 32px 16px; background: #07080a; color: rgba(255,255,255,.92); }
section { width: min(560px, 100%); display: grid; gap: 14px; padding: 28px; border: 1px solid rgba(255,255,255,.08); border-radius: 24px; background: #121212; }
h1 { margin: 0; font-size: 32px; letter-spacing: -.03em; }
p, label { color: rgba(255,255,255,.68); line-height: 1.7; }
label { display: flex; gap: 10px; align-items: flex-start; }
button, a { justify-self: start; min-height: 42px; border: 0; border-radius: 999px; padding: 0 16px; background: #fff; color: #111; font: inherit; }
button:disabled { opacity: .5; }
.profiles { display: flex; flex-wrap: wrap; gap: 8px; }
.profiles button { background: transparent; color: inherit; border: 1px solid rgba(255,255,255,.16); }
.profiles button.active { background: #fff; color: #111; }
</style>
