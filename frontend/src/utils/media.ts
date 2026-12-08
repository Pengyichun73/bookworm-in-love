const mediaBaseUrl = (import.meta.env.VITE_MEDIA_BASE_URL || '').replace(/\/$/, '');

const mediaPrefixes = [
  'https://listen-api.takagihub.online/media/tingshu/',
  'http://192.168.37.130:9000/tingshu/',
  'http://127.0.0.1:19000/tingshu/',
];

export function resolveMediaUrl(value: string): string {
  if (!mediaBaseUrl) return value;
  if (value.startsWith('/media/tingshu/')) return `${mediaBaseUrl}/tingshu/${value.slice('/media/tingshu/'.length)}`;
  const prefix = mediaPrefixes.find(candidate => value.startsWith(candidate));
  return prefix ? `${mediaBaseUrl}/tingshu/${value.slice(prefix.length)}` : value;
}
