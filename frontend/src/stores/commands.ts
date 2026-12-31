import { computed, ref, shallowRef } from 'vue';
import { defineStore } from 'pinia';
import { useRouter } from 'vue-router';
import { usePlayerStore } from './player';
import { useLibraryStore } from './library';
import { usePlaylistsStore } from './playlists';
import { useAuthStore } from './auth';
import { useStudyFocusStore } from './studyFocus';
import { isDemoMode } from '../config';
import type { ListeningAlbum } from '../data/catalog';
import { seekBackwardSeconds, seekForwardSeconds } from '../utils/playback';
import { hasModalOverlay } from '../composables/useOverlay';

export type CommandId = 'search.focus' | 'player.toggle' | 'player.backward' | 'player.forward' | 'player.previous' | 'player.next'
  | 'player.queue' | 'player.detail' | 'player.latest'
  | 'focus.open' | 'focus.abA' | 'focus.abB' | 'focus.abClear' | 'focus.quickNote' | 'focus.ambientToggle'
  | 'album.open' | 'album.save' | 'album.copy'
  | 'nav.discovery' | 'nav.categories' | 'nav.library' | 'nav.history' | 'nav.activity' | 'nav.profile' | 'nav.settings';
export interface CommandInvocation { id: CommandId; album?: ListeningAlbum }
export interface CommandView {
  id: CommandId;
  label: string;
  description: string;
  icon: string;
  shortcut?: string;
  disabled?: boolean;
}
interface CommandAction extends CommandView { run: () => unknown | Promise<unknown> }
type HostCommandId = 'search.focus';

export const useCommandsStore = defineStore('commands', () => {
  const router = useRouter();
  const player = computed(() => usePlayerStore());
  const library = useLibraryStore();
  const playlists = usePlaylistsStore();
  const auth = useAuthStore();
  const studyFocus = computed(() => useStudyFocusStore());
  const open = ref(false);
  const hosts = shallowRef(new Map<HostCommandId, () => unknown | Promise<unknown>>());
  const busy = ref(new Set<string>());
  const definitions = new Map<CommandId, (invocation: CommandInvocation) => CommandAction>();
  function define(id: CommandId, describe: (invocation: CommandInvocation) => Omit<CommandAction, 'id'>) {
    definitions.set(id, invocation => ({ ...describe(invocation), id }));
  }
  define('search.focus', () => ({ label: '聚焦内容搜索', description: '在顶栏搜索专辑或创作者', icon: 'Search', disabled: !hosts.value.has('search.focus'), run: () => hosts.value.get('search.focus')?.() }));
  define('player.toggle', () => ({ label: player.value.playing ? '暂停收听' : '播放 / 继续收听', description: '使用当前播放器与原播放鉴权', icon: player.value.playing ? 'Pause' : 'Play', shortcut: 'Space', disabled: !player.value.chapter || player.value.loading, run: player.value.toggle }));
  define('player.backward', () => ({ label: `后退 ${seekBackwardSeconds} 秒`, description: '在当前声音内定位', icon: 'RotateCcw', shortcut: '←', disabled: !player.value.duration || player.value.loading, run: () => player.value.seekBy(-1) }));
  define('player.forward', () => ({ label: `前进 ${seekForwardSeconds} 秒`, description: '在当前声音内定位', icon: 'RotateCw', shortcut: '→', disabled: !player.value.duration || player.value.loading, run: () => player.value.seekBy(1) }));
  define('player.previous', () => ({ label: '上一章', description: '沿用当前专辑队列和分页规则', icon: 'SkipBack', disabled: !player.value.chapter || player.value.loading || player.value.queuePageLoading, run: () => player.value.skip(-1) }));
  define('player.next', () => ({ label: '下一章', description: '沿用当前专辑队列和分页规则', icon: 'SkipForward', disabled: !player.value.chapter || player.value.loading || player.value.queuePageLoading, run: () => player.value.skip(1) }));
  define('player.queue', () => ({ label: player.value.queueOpen ? '关闭播放队列' : '打开播放队列', description: '查看当前队列、定时与书签', icon: 'ListMusic', run: () => { player.value.queueOpen = !player.value.queueOpen; } }));
  define('player.detail', () => ({ label: '查看当前声音', description: player.value.chapter?.title || '先选择一段声音', icon: 'Headphones', disabled: !player.value.chapter, run: () => player.value.chapter && router.push(`/track/${encodeURIComponent(String(player.value.chapter.id))}`) }));
  define('player.latest', () => ({ label: '继续最近收听', description: auth.isAuthenticated ? '比较当前账号的本机与云端记录' : '登录并连接内容服务后可用', icon: 'History', disabled: isDemoMode || !auth.isAuthenticated || player.value.loading, run: player.value.resumeLatest }));
  define('focus.open', () => ({ label: studyFocus.value.panelOpen ? '关闭精听与专注' : '打开精听与专注', description: 'AB 复读、声景混音、番茄专注与快速笔记', icon: 'Sparkles', run: () => studyFocus.value.togglePanel() }));
  define('focus.abA', () => ({ label: 'AB 复读：设为 A 点', description: '标记当前播放位置为复读起点', icon: 'Repeat', shortcut: '[', disabled: !player.value.chapter || !player.value.duration || player.value.loading, run: () => studyFocus.value.setPointA() }));
  define('focus.abB', () => ({ label: 'AB 复读：设为 B 点', description: '标记当前播放位置为复读终点并开启复读', icon: 'Repeat', shortcut: ']', disabled: !player.value.chapter || !player.value.duration || player.value.loading, run: () => studyFocus.value.setPointB() }));
  define('focus.abClear', () => ({ label: 'AB 复读：清除区间', description: '清除当前 AB 复读标记', icon: 'X', shortcut: '\\', disabled: studyFocus.value.pointA === null && studyFocus.value.pointB === null, run: () => studyFocus.value.resetAb() }));
  define('focus.quickNote', () => ({ label: '快速时间戳笔记', description: '捕获当前时间并打开精听速记面板', icon: 'FileText', shortcut: 'Alt+N', run: () => studyFocus.value.openQuickNote() }));
  define('focus.ambientToggle', () => ({ label: studyFocus.value.ambientEnabled ? '关闭背景声景混音' : '开启背景声景混音', description: 'Web Audio 柔和环境声与主音频混音', icon: 'Waves', disabled: !studyFocus.value.ambientSupported, run: () => studyFocus.value.toggleAmbient() }));
  const routes: { id: CommandId; label: string; path: string; icon: string }[] = [
    { id: 'nav.discovery', label: '前往发现', path: '/', icon: 'Compass' },
    { id: 'nav.categories', label: '浏览分类', path: '/categories', icon: 'LayoutGrid' },
    { id: 'nav.library', label: '打开我的书架', path: '/library', icon: 'Library' },
    { id: 'nav.history', label: '查看本机收听历史', path: '/history', icon: 'History' },
    { id: 'nav.activity', label: '查看云端记录', path: '/activity', icon: 'History' },
    { id: 'nav.profile', label: '打开个人主页', path: '/profile', icon: 'User' },
    { id: 'nav.settings', label: '打开设置', path: '/settings', icon: 'Settings' },
  ];
  for (const route of routes) define(route.id, () => ({ label: route.label, description: '打开现有页面，保留原权限与登录提示', icon: route.icon, run: () => router.push(route.path) }));
  define('album.open', invocation => {
    const album = invocation.album || player.value.album;
    return { label: '打开专辑', description: album?.title || '先选择专辑', icon: 'BookOpen', disabled: !album, run: () => album && router.push(`/album/${encodeURIComponent(String(album.id))}`) };
  });
  define('album.save', invocation => {
    const album = invocation.album || player.value.album;
    return { label: '收录到书架…', description: album?.title || '先选择专辑；可多选书架，不等同于云端订阅', icon: 'Heart', disabled: !album, run: () => playlists.choose(album) };
  });
  define('album.copy', invocation => {
    const album = invocation.album || player.value.album;
    return { label: '复制专辑链接', description: album?.title || '先选择专辑', icon: 'ArrowUpRight', disabled: !album, run: async () => {
      if (!album) return;
      await navigator.clipboard.writeText(new URL(`/album/${encodeURIComponent(String(album.id))}`, location.origin).href);
      library.notify('专辑链接已复制');
    } };
  });
  function key(invocation: CommandInvocation) { return `${invocation.id}:${invocation.album?.id ?? ''}`; }
  function resolve(invocation: CommandInvocation): CommandView | undefined {
    const command = definitions.get(invocation.id)?.(invocation);
    if (!command) return undefined;
    const { run: _run, ...view } = command;
    return { ...view, disabled: command.disabled || busy.value.has(key(invocation)) };
  }
  const paletteCommands = computed(() => [...definitions.keys()].map(id => resolve({ id })!));
  async function execute(invocation: CommandInvocation) {
    const command = definitions.get(invocation.id)?.(invocation);
    const commandKey = key(invocation);
    if (!command || command.disabled || busy.value.has(commandKey)) return false;
    busy.value.add(commandKey);
    try { await command.run(); return true; }
    catch (failure) { library.notify(failure instanceof Error ? failure.message : '操作未完成，请稍后重试。', { kind: 'error' }); return false; }
    finally { busy.value.delete(commandKey); }
  }
  function registerHostCommand(id: HostCommandId, run: () => unknown | Promise<unknown>) {
    hosts.value = new Map(hosts.value).set(id, run);
    return () => {
      if (hosts.value.get(id) !== run) return;
      const next = new Map(hosts.value);
      next.delete(id);
      hosts.value = next;
    };
  }
  function openPalette() {
    if (open.value) return;
    if (router.currentRoute.value.meta.embed || hasModalOverlay()) return;
    open.value = true;
  }
  function closePalette() { open.value = false; }
  return { open, paletteCommands, resolve, execute, registerHostCommand, openPalette, closePalette };
});
