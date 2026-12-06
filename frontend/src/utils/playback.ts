export const playbackSpeeds: readonly number[] = [0.75, 1, 1.25, 1.5, 2];
export const seekBackwardSeconds = 15;
export const seekForwardSeconds = 30;

export function smartRewindSeconds(pausedMilliseconds: number): number {
  if (!Number.isFinite(pausedMilliseconds) || pausedMilliseconds < 30000) return 0;
  if (pausedMilliseconds < 5 * 60000) return 5;
  return pausedMilliseconds < 30 * 60000 ? 10 : 30;
}

export function isPlaybackSpeed(value: unknown): value is number {
  return typeof value === 'number' && playbackSpeeds.includes(value);
}

export function remainingListeningSeconds(duration: number, position: number, speed: number): number | null {
  if (!Number.isFinite(duration) || duration <= 0 || !Number.isFinite(position) || !Number.isFinite(speed) || speed <= 0) return null;
  return Math.ceil((duration - Math.max(0, Math.min(duration, position))) / speed);
}
