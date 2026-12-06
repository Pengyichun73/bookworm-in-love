export interface SpectrumCapability {
  state: 'no-source' | 'unsupported' | 'external-unverified' | 'same-origin-unverified' | 'invalid-source';
  available: false;
  message: string;
}

export function inspectSpectrumCapability(source: string, origin: string, webAudioSupported: boolean): SpectrumCapability {
  if (!source) return { state: 'no-source', available: false, message: '载入当前声音后可查看频谱支持情况。' };
  if (!webAudioSupported) return { state: 'unsupported', available: false, message: '当前浏览器未提供所需的音频分析能力，继续使用普通播放。' };
  try {
    const url = new URL(source, origin);
    if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password) {
      return { state: 'invalid-source', available: false, message: '此音源类型尚未通过频谱兼容审查，继续使用普通播放。' };
    }
    if (url.origin !== new URL(origin).origin) {
      return { state: 'external-unverified', available: false, message: '当前音源的跨域分析权限尚未验证，频谱暂不可用。' };
    }
    return { state: 'same-origin-unverified', available: false, message: '当前音源尚未完成频谱兼容确认，暂保留普通播放。' };
  } catch {
    return { state: 'invalid-source', available: false, message: '无法确认此音源的分析兼容性，频谱暂不可用。' };
  }
}
