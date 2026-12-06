import { onScopeDispose } from 'vue';

export function usePlaybackChannel(audio: HTMLAudioElement, relinquish: () => void, canClaim: () => boolean = () => true) {
  if (typeof BroadcastChannel === 'undefined' || typeof crypto === 'undefined' || typeof crypto.getRandomValues !== 'function') return;
  let tabId: string;
  let channel: BroadcastChannel;
  try {
    tabId = [...crypto.getRandomValues(new Uint32Array(4))].map(value => value.toString(16).padStart(8, '0')).join('');
    channel = new BroadcastChannel('bookworm.playback');
  } catch { return; }
  let claimTime = 0;
  let latestTime = 0;
  let latestTab = '';
  function claim() {
    if (!canClaim()) return;
    claimTime = Math.max(Date.now(), latestTime + 1);
    latestTime = claimTime;
    latestTab = tabId;
    try { channel.postMessage({ type: 'claim', tabId, claimedAt: claimTime }); } catch { }
  }
  channel.onmessage = event => {
    const message = event.data;
    if (!message || message.type !== 'claim' || typeof message.tabId !== 'string' || !/^[a-f0-9]{32}$/.test(message.tabId) || message.tabId === tabId || !Number.isSafeInteger(message.claimedAt) || message.claimedAt < 0) return;
    if (message.claimedAt < latestTime || (message.claimedAt === latestTime && message.tabId <= latestTab)) return;
    latestTime = message.claimedAt;
    latestTab = message.tabId;
    relinquish();
  };
  audio.addEventListener('playing', claim);
  onScopeDispose(() => { audio.removeEventListener('playing', claim); channel.close(); });
}
