import { onScopeDispose, watch } from 'vue';
import { seekBackwardSeconds, seekForwardSeconds } from '../utils/playback';

interface MediaIdentity {
  title: string;
  artist: string;
  album: string;
  cover: string;
}

export function useMediaSession(audio: HTMLAudioElement, identity: () => MediaIdentity | null, actions: {
  play: () => Promise<void>;
  pause: () => void;
  skip: (direction: number) => Promise<void>;
  seek: (position: number) => void;
}) {
  if (!('mediaSession' in navigator) || !navigator.mediaSession) return;
  const session = navigator.mediaSession;
  const registered: MediaSessionAction[] = [];

  function updatePositionState() {
    const { duration, currentTime: position, playbackRate } = audio;
    if (!session.setPositionState) return;
    try {
      if (!identity() || !Number.isFinite(duration) || duration <= 0 || !Number.isFinite(position) || position < 0 || position > duration || !Number.isFinite(playbackRate) || playbackRate <= 0) session.setPositionState();
      else session.setPositionState({ duration, position, playbackRate });
    } catch { }
  }

  function updatePlaybackState() {
    try { session.playbackState = !identity() ? 'none' : audio.paused || audio.ended ? 'paused' : 'playing'; } catch { }
    updatePositionState();
  }

  const handlers: Partial<Record<MediaSessionAction, MediaSessionActionHandler>> = {
    play: () => { void actions.play().catch(() => {}); },
    pause: actions.pause,
    previoustrack: () => { void actions.skip(-1).catch(() => {}); },
    nexttrack: () => { void actions.skip(1).catch(() => {}); },
    seekto: details => { if (Number.isFinite(details.seekTime)) actions.seek(details.seekTime!); },
    seekbackward: details => { const offset = details.seekOffset ?? seekBackwardSeconds; if (Number.isFinite(offset) && offset > 0) actions.seek(audio.currentTime - offset); },
    seekforward: details => { const offset = details.seekOffset ?? seekForwardSeconds; if (Number.isFinite(offset) && offset > 0) actions.seek(audio.currentTime + offset); },
  };
  for (const [action, handler] of Object.entries(handlers)) {
    try { session.setActionHandler(action as MediaSessionAction, handler!); registered.push(action as MediaSessionAction); } catch { }
  }
  watch(identity, value => {
    try {
      let artwork: MediaImage[] = [];
      if (value?.cover) {
        const url = new URL(value.cover, location.href);
        if (['http:', 'https:'].includes(url.protocol)) artwork = [{ src: url.href }];
      }
      if (typeof MediaMetadata !== 'undefined') session.metadata = value ? new MediaMetadata({ title: value.title, artist: value.artist, album: value.album, artwork }) : null;
    } catch { session.metadata = null; }
    updatePlaybackState();
  }, { immediate: true, flush: 'sync' });
  const events = ['play', 'pause', 'ended', 'loadedmetadata', 'durationchange', 'timeupdate', 'seeked', 'ratechange', 'emptied', 'error'];
  for (const event of events) audio.addEventListener(event, updatePlaybackState);
  onScopeDispose(() => {
    for (const event of events) audio.removeEventListener(event, updatePlaybackState);
    for (const action of registered) { try { session.setActionHandler(action, null); } catch { } }
    try { session.metadata = null; session.playbackState = 'none'; session.setPositionState?.(); } catch { }
  });
}
