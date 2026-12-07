const supportedPath = /^\/(?:album|creator|track)\/[1-9]\d*$/;

export function safeContentPath(value: string | undefined | null) {
  if (typeof value !== 'string' || !supportedPath.test(value)) return null;
  const identity = Number(value.slice(value.lastIndexOf('/') + 1));
  return Number.isSafeInteger(identity) ? value : null;
}

export function positiveIdentity(value: unknown): value is number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value > 0;
}
