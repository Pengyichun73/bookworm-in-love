import coastalDusk from '../assets/soundscapes/coastal-dusk.png';
import poolLight from '../assets/soundscapes/pool-light.png';
import warmRoom from '../assets/soundscapes/warm-room.png';

export const photoSoundscapes = [
  { id: 'coastal-dusk', name: '海岸暮色', caption: '沿着海平线，把一天慢慢放下', color: '#a78070', image: coastalDusk, position: '70% center', index: '01', mood: 'DUSK / COAST' },
  { id: 'pool-light', name: '青蓝水光', caption: '让光与水的纹理，留一点呼吸', color: '#609aa3', image: poolLight, position: '65% center', index: '02', mood: 'LIGHT / WATER' },
  { id: 'warm-room', name: '暖夜留声', caption: '关小世界的声音，留一盏暖灯', color: '#8f623e', image: warmRoom, position: '72% center', index: '03', mood: 'NIGHT / ROOM' },
] as const;

export type PhotoSoundscape = typeof photoSoundscapes[number];
export type PhotoSoundscapeId = PhotoSoundscape['id'];
