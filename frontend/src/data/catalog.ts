import type { ContentVisualFields } from '../api/albums/interfaces';

export interface ListeningAlbum extends ContentVisualFields {
  id: number | string;
  title: string;
  titleHighlight?: string;
  creator: string;
  creatorId?: number;
  category: string;
  cover: string;
  description: string;
  count: number;
  demo: boolean;
  payType?: string;
  priceType?: string;
}

export interface ListeningChapter extends ContentVisualFields {
  coverUrl?: string | null;
  previewStartSec?: number | null;
  previewEndSec?: number | null;
  previewSource?: string | null;
  resumePosition?: number;
  id: number | string;
  title: string;
  duration: number;
  mediaUrl?: string;
  locked?: boolean;
  accessState?: string;
  accessLabel?: string;
  status?: string;
  isOpen?: string;
}

export const categories = ['全部', '有声小说', '人文历史', '知识成长', '生活方式', '播客电台'];

const makeAlbum = (id: string, title: string, category: string, cover: number, description: string, count: number): ListeningAlbum => ({
  id, title, category, cover: `/covers/cover-${String(cover).padStart(2, '0')}.jpg`, description, count,
  creator: '恋上听书编辑部', demo: true,
});

export const demoAlbums: ListeningAlbum[] = [
  makeAlbum('demo-wander', '漫游人间', '人文历史', 3, '在平凡的日子里，重新发现生活的辽阔。关于城市、自然，以及那些不必匆忙走过的日常。', 12),
  makeAlbum('demo-mountain', '山海之间', '有声小说', 7, '群山之外，还有未曾抵达的世界。一场穿过雾霭、山川与想象的声音旅程。', 16),
  makeAlbum('demo-time', '在时间里散步', '播客电台', 5, '收集生活里细小而具体的瞬间，和你聊聊时间、关系，以及我们正在成为的人。', 10),
  makeAlbum('demo-slow', '慢下来，生活自有答案', '生活方式', 6, '一杯热茶，一本书，一个安静的午后。把忙碌的生活调到适合自己的速度。', 12),
  makeAlbum('demo-universe', '把宇宙讲给你听', '知识成长', 8, '从夜空中的第一颗星开始，听懂宇宙的故事，也重新理解我们与世界的距离。', 12),
  makeAlbum('demo-city', '读懂一座城', '人文历史', 9, '穿过街巷与灯火，在建筑、食物与人的故事里，读懂一座城的过去和现在。', 12),
  makeAlbum('demo-morning', '清晨，给自己十分钟', '生活方式', 10, '留十分钟给清晨，留一点空间给自己。用温和的声音开启新的一天。', 10),
  makeAlbum('demo-detective', '夜行侦探录：无眠公馆', '有声小说', 11, '雨夜、旧公馆与一封迟来的信。每一道线索，都藏着另一种可能。', 12),
  makeAlbum('demo-dynasty', '大秦风起：六国终局', '人文历史', 12, '回到历史的转折处，在人与时代的相遇中，听见山河变迁的回声。', 12),
  makeAlbum('demo-stars', '最后的星际遗民', '有声小说', 13, '当星图上的最后一盏灯熄灭，一艘孤独的飞船仍在寻找回家的坐标。', 12),
  makeAlbum('demo-distance', '声音里的远方', '播客电台', 2, '走进声音里的旷野，听见风与树木。把想去的远方，暂时留在耳边。', 8),
];

const chapterNames = ['把生活调成喜欢的频率', '在日常里寻找微小的光', '一个人的午后，也很好', '别急着赶路，听听风', '愿你拥有自己的节奏', '把每一天，过成一首诗', '沿着街角，走进故事', '与远方交换一个梦', '允许生活慢慢发生', '把答案留给时间', '在声音里与自己相遇', '下一段旅程，正在开始'];

export function demoChapters(album: ListeningAlbum): ListeningChapter[] {
  return chapterNames.slice(0, Math.min(album.count, chapterNames.length)).map((title, index) => ({
    id: `${album.id}-chapter-${index + 1}`, title: `第 ${index + 1} 章 · ${title}`, duration: 0,
  }));
}

export const recommendations = [demoAlbums[3], demoAlbums[1], demoAlbums[4], demoAlbums[5], demoAlbums[6]];
export const rankedAlbums = [demoAlbums[7], demoAlbums[8], demoAlbums[9]];
