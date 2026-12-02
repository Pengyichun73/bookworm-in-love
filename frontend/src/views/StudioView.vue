<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useLibraryStore } from '../stores/library';
import { readLocal, saveLocal } from '../utils/storage';
import AppIcon from '../components/AppIcon.vue';

interface LocalDraft { title: string; category: string; intro: string; savedAt?: number }
const library = useLibraryStore();
const draft = reactive(readLocal<LocalDraft>('bookworm.creator-draft', { title: '', category: '人文历史', intro: '' }));
const saving = ref(false);

function saveDraft() {
  saving.value = true;
  draft.savedAt = Date.now();
  saveLocal('bookworm.creator-draft', draft);
  library.notify('草稿已保存在当前浏览器，尚未上传或发布。');
  saving.value = false;
}
</script>

<template>
  <section class="page-heading"><div><span class="eyebrow">EVERY VOICE HAS A STORY</span><h1>创作中心</h1><p>把你的故事，说给世界听。</p></div><span class="quiet-tag">本地草稿模式</span></section>
  <section class="studio-banner"><div><span class="eyebrow">YOUR NEXT CHAPTER</span><h2>从一个想法，<br />到一段被听见的声音。</h2><p>整理专辑的标题与介绍，先把灵感留下。</p></div><AppIcon name="Mic" :size="92" :stroke-width="1" /></section>
  <div class="studio-grid"><form class="editor-panel" @submit.prevent="saveDraft"><header><h2>专辑草稿</h2><span>{{ draft.savedAt ? `本地保存于 ${new Date(draft.savedAt).toLocaleString('zh-CN')}` : '尚未保存' }}</span></header><label>专辑名称<input v-model="draft.title" placeholder="为你的新故事起个名字" /></label><label>内容分类<select v-model="draft.category"><option v-for="category in ['有声小说', '人文历史', '知识成长', '生活方式', '播客电台']" :key="category">{{ category }}</option></select></label><label>专辑介绍<textarea v-model="draft.intro" rows="6" placeholder="介绍你的专辑、声音和想传递的故事…"></textarea></label><div class="editor-actions"><button class="primary-button" type="submit" :disabled="saving"><AppIcon name="Check" :size="17" />保存本地草稿</button><button class="secondary-button" type="button" @click="library.notify('上传与发布需要已连接的账号和内容服务，目前尚未开放。')"><AppIcon name="Upload" :size="17" />上传与发布</button></div></form><aside class="album-about"><span class="eyebrow">BEFORE YOU PUBLISH</span><h2>好内容，从认真准备开始</h2><p>用清晰的标题介绍主题，写下专辑面向的听众，以及他们将听到什么。</p><div class="about-divider"></div><h3>当前发布状态</h3><p>网页草稿只保存在本机。实际封面上传、音频上传、内容审核与发布，需要完成账号及后端接入。</p><p class="soft-note">原有专辑、声音及上传接口已保留；此页面不会模拟审核或发布成功。</p></aside></div>
</template>
