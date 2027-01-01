export type AmbientSceneId = 'coastal' | 'rain' | 'vinyl' | 'pink';

export interface AmbientScenePreset {
  id: AmbientSceneId;
  name: string;
  description: string;
  photoId?: 'coastal-dusk' | 'pool-light' | 'warm-room';
}

export const ambientScenePresets: readonly AmbientScenePreset[] = [
  { id: 'coastal', name: '海岸轻浪', description: '低频潮汐起伏，适合长篇慢听', photoId: 'coastal-dusk' },
  { id: 'rain', name: '檐下细雨', description: '柔和雨幕白噪，隔绝环境杂音', photoId: 'pool-light' },
  { id: 'vinyl', name: '暖夜留声', description: '温暖低噪与轻微黑胶质感', photoId: 'warm-room' },
  { id: 'pink', name: '柔粉专注', description: '均衡粉红噪声，减轻听觉疲劳' },
] as const;

export function isAmbientSceneId(value: unknown): value is AmbientSceneId {
  return value === 'coastal' || value === 'rain' || value === 'vinyl' || value === 'pink';
}

interface ActiveGraph {
  stop: () => void;
}

function getAudioContextConstructor(): typeof AudioContext | null {
  if (typeof window === 'undefined') return null;
  const ctor = window.AudioContext || (window as Window & { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
  return typeof ctor === 'function' ? ctor : null;
}

function createNoiseBuffer(ctx: AudioContext, type: 'white' | 'pink' | 'brown', seconds = 4): AudioBuffer {
  const length = Math.max(1, Math.floor(ctx.sampleRate * seconds));
  const buffer = ctx.createBuffer(2, length, ctx.sampleRate);
  for (let ch = 0; ch < 2; ch++) {
    const data = buffer.getChannelData(ch);
    if (type === 'white') {
      for (let i = 0; i < length; i++) data[i] = Math.random() * 2 - 1;
    } else if (type === 'pink') {
      let b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0;
      for (let i = 0; i < length; i++) {
        const white = Math.random() * 2 - 1;
        b0 = 0.99886 * b0 + white * 0.0555179;
        b1 = 0.99332 * b1 + white * 0.0750759;
        b2 = 0.96900 * b2 + white * 0.1538520;
        b3 = 0.86650 * b3 + white * 0.3104856;
        b4 = 0.55000 * b4 + white * 0.5329522;
        b5 = -0.7616 * b5 - white * 0.0168980;
        data[i] = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362) * 0.11;
        b6 = white * 0.115926;
      }
    } else {
      let last = 0;
      for (let i = 0; i < length; i++) {
        const white = Math.random() * 2 - 1;
        last = (last + 0.02 * white) / 1.02;
        data[i] = Math.max(-1, Math.min(1, last * 3.2));
      }
    }
  }
  return buffer;
}

function createVinylCrackleBuffer(ctx: AudioContext, seconds = 6): AudioBuffer {
  const length = Math.max(1, Math.floor(ctx.sampleRate * seconds));
  const buffer = ctx.createBuffer(2, length, ctx.sampleRate);
  for (let ch = 0; ch < 2; ch++) {
    const data = buffer.getChannelData(ch);
    for (let i = 0; i < length; i++) {
      const r = Math.random();
      if (r < 0.00035) {
        data[i] = (Math.random() * 2 - 1) * 0.55;
      } else if (r < 0.0012) {
        data[i] = (Math.random() * 2 - 1) * 0.16;
      } else {
        data[i] = 0;
      }
    }
  }
  return buffer;
}

export class AmbientAudioEngine {
  private ctx: AudioContext | null = null;
  private masterGain: GainNode | null = null;
  private activeGraph: ActiveGraph | null = null;
  private currentScene: AmbientSceneId | null = null;
  private stopTimer: ReturnType<typeof setTimeout> | undefined;
  private targetVolume = 0.28;
  private revision = 0;

  get supported(): boolean {
    return getAudioContextConstructor() !== null;
  }

  private ensureContext(): AudioContext | null {
    if (this.ctx) return this.ctx;
    const Ctor = getAudioContextConstructor();
    if (!Ctor) return null;
    try {
      const ctx = new Ctor();
      const gain = ctx.createGain();
      gain.gain.setValueAtTime(0, ctx.currentTime);
      gain.connect(ctx.destination);
      this.ctx = ctx;
      this.masterGain = gain;
      return ctx;
    } catch {
      return null;
    }
  }

  private buildScene(ctx: AudioContext, dest: AudioNode, scene: AmbientSceneId): ActiveGraph {
    const nodes: AudioNode[] = [];
    const sources: AudioScheduledSourceNode[] = [];

    if (scene === 'coastal') {
      const src = ctx.createBufferSource();
      src.buffer = createNoiseBuffer(ctx, 'brown', 5);
      src.loop = true;
      const lowpass = ctx.createBiquadFilter();
      lowpass.type = 'lowpass';
      lowpass.frequency.setValueAtTime(420, ctx.currentTime);
      lowpass.Q.setValueAtTime(0.7, ctx.currentTime);

      const waveGain = ctx.createGain();
      waveGain.gain.setValueAtTime(0.42, ctx.currentTime);

      const lfo = ctx.createOscillator();
      lfo.type = 'sine';
      lfo.frequency.setValueAtTime(0.11, ctx.currentTime);
      const lfoGain = ctx.createGain();
      lfoGain.gain.setValueAtTime(0.26, ctx.currentTime);
      const filterLfoGain = ctx.createGain();
      filterLfoGain.gain.setValueAtTime(190, ctx.currentTime);

      lfo.connect(lfoGain);
      lfoGain.connect(waveGain.gain);
      lfo.connect(filterLfoGain);
      filterLfoGain.connect(lowpass.frequency);

      src.connect(lowpass);
      lowpass.connect(waveGain);
      waveGain.connect(dest);

      src.start();
      lfo.start();
      sources.push(src, lfo);
      nodes.push(lowpass, waveGain, lfoGain, filterLfoGain);
    } else if (scene === 'rain') {
      const src = ctx.createBufferSource();
      src.buffer = createNoiseBuffer(ctx, 'white', 4);
      src.loop = true;
      const bandpass = ctx.createBiquadFilter();
      bandpass.type = 'bandpass';
      bandpass.frequency.setValueAtTime(1400, ctx.currentTime);
      bandpass.Q.setValueAtTime(0.55, ctx.currentTime);
      const highshelf = ctx.createBiquadFilter();
      highshelf.type = 'highshelf';
      highshelf.frequency.setValueAtTime(3600, ctx.currentTime);
      highshelf.gain.setValueAtTime(-10, ctx.currentTime);
      const rainGain = ctx.createGain();
      rainGain.gain.setValueAtTime(0.26, ctx.currentTime);

      src.connect(bandpass);
      bandpass.connect(highshelf);
      highshelf.connect(rainGain);
      rainGain.connect(dest);
      src.start();
      sources.push(src);
      nodes.push(bandpass, highshelf, rainGain);
    } else if (scene === 'vinyl') {
      const humSrc = ctx.createBufferSource();
      humSrc.buffer = createNoiseBuffer(ctx, 'brown', 4);
      humSrc.loop = true;
      const humFilter = ctx.createBiquadFilter();
      humFilter.type = 'lowpass';
      humFilter.frequency.setValueAtTime(240, ctx.currentTime);
      const humGain = ctx.createGain();
      humGain.gain.setValueAtTime(0.22, ctx.currentTime);
      humSrc.connect(humFilter);
      humFilter.connect(humGain);
      humGain.connect(dest);

      const crackleSrc = ctx.createBufferSource();
      crackleSrc.buffer = createVinylCrackleBuffer(ctx, 6);
      crackleSrc.loop = true;
      const crackleFilter = ctx.createBiquadFilter();
      crackleFilter.type = 'bandpass';
      crackleFilter.frequency.setValueAtTime(2600, ctx.currentTime);
      crackleFilter.Q.setValueAtTime(1.1, ctx.currentTime);
      const crackleGain = ctx.createGain();
      crackleGain.gain.setValueAtTime(0.32, ctx.currentTime);
      crackleSrc.connect(crackleFilter);
      crackleFilter.connect(crackleGain);
      crackleGain.connect(dest);

      humSrc.start();
      crackleSrc.start();
      sources.push(humSrc, crackleSrc);
      nodes.push(humFilter, humGain, crackleFilter, crackleGain);
    } else {
      const src = ctx.createBufferSource();
      src.buffer = createNoiseBuffer(ctx, 'pink', 5);
      src.loop = true;
      const lowpass = ctx.createBiquadFilter();
      lowpass.type = 'lowpass';
      lowpass.frequency.setValueAtTime(1800, ctx.currentTime);
      const pinkGain = ctx.createGain();
      pinkGain.gain.setValueAtTime(0.45, ctx.currentTime);

      src.connect(lowpass);
      lowpass.connect(pinkGain);
      pinkGain.connect(dest);
      src.start();
      sources.push(src);
      nodes.push(lowpass, pinkGain);
    }

    return {
      stop: () => {
        for (const source of sources) {
          try { source.stop(); } catch { }
          try { source.disconnect(); } catch { }
        }
        for (const node of nodes) {
          try { node.disconnect(); } catch { }
        }
      },
    };
  }

  private rampGain(target: number, durationMs = 300) {
    if (!this.ctx || !this.masterGain) return;
    const now = this.ctx.currentTime;
    const gain = this.masterGain.gain;
    try {
      gain.cancelScheduledValues(now);
      gain.setValueAtTime(gain.value, now);
      gain.linearRampToValueAtTime(Math.max(0, Math.min(1, target)), now + Math.max(0.02, durationMs / 1000));
    } catch { }
  }

  async start(scene: AmbientSceneId, volume: number, fadeMs = 300): Promise<boolean> {
    clearTimeout(this.stopTimer);
    this.stopTimer = undefined;
    this.targetVolume = Math.max(0, Math.min(1, Number.isFinite(volume) ? volume : 0.28));
    const revision = ++this.revision;
    const ctx = this.ensureContext();
    if (!ctx || !this.masterGain) return false;
    try {
      if (ctx.state === 'suspended') await ctx.resume();
    } catch {
      return false;
    }
    if (revision !== this.revision || ctx.state !== 'running') return false;
    if (!this.activeGraph || this.currentScene !== scene) {
      this.activeGraph?.stop();
      this.activeGraph = this.buildScene(ctx, this.masterGain, scene);
      this.currentScene = scene;
    }
    this.rampGain(this.targetVolume, fadeMs);
    return true;
  }

  setVolume(volume: number, fadeMs = 120) {
    this.targetVolume = Math.max(0, Math.min(1, Number.isFinite(volume) ? volume : 0.28));
    if (this.activeGraph && !this.stopTimer) this.rampGain(this.targetVolume, fadeMs);
  }

  pause(fadeMs = 300) {
    this.revision++;
    clearTimeout(this.stopTimer);
    if (!this.activeGraph || !this.ctx) return;
    this.rampGain(0, fadeMs);
    this.stopTimer = setTimeout(() => {
      this.activeGraph?.stop();
      this.activeGraph = null;
      this.currentScene = null;
    }, fadeMs + 40);
  }

  async playChime(volume = 0.22): Promise<void> {
    const safeVolume = Math.max(0, Math.min(0.4, Number.isFinite(volume) ? volume : 0.22));
    if (safeVolume <= 0) return;
    const ctx = this.ensureContext();
    if (!ctx) return;
    try {
      if (ctx.state === 'suspended') await ctx.resume();
      const now = ctx.currentTime;
      const notes = [523.25, 659.25];
      notes.forEach((freq, index) => {
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.type = 'sine';
        const start = now + index * 0.16;
        osc.frequency.setValueAtTime(freq, start);
        gain.gain.setValueAtTime(0.0001, start);
        gain.gain.exponentialRampToValueAtTime(safeVolume, start + 0.03);
        gain.gain.exponentialRampToValueAtTime(0.0001, start + 0.55);
        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start(start);
        osc.stop(start + 0.6);
      });
    } catch { }
  }

  dispose() {
    this.revision++;
    clearTimeout(this.stopTimer);
    this.stopTimer = undefined;
    this.activeGraph?.stop();
    this.activeGraph = null;
    this.currentScene = null;
    if (this.ctx) {
      const ctx = this.ctx;
      this.ctx = null;
      this.masterGain = null;
      void ctx.close().catch(() => { });
    }
  }
}
