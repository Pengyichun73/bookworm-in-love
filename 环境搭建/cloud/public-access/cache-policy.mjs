export function responseCacheControl(method, pathname, status) {
  if (!['GET', 'HEAD'].includes(method) || ![200, 304].includes(status)) return 'private, no-store';
  if (/^\/assets\/[a-zA-Z0-9_.-]+-[a-zA-Z0-9_-]{8,}\.(?:js|css|woff2?|png|jpe?g|webp|avif)$/.test(pathname)) {
    return 'private, max-age=31536000, immutable';
  }
  if (/^\/avatars\/listener-(?:mint|amber|sky|coral|lilac|teal)\.svg$/.test(pathname)) {
    return 'private, max-age=300, must-revalidate';
  }
  if (/^\/media\/tingshu\/[a-f0-9]{32}\.(?:png|jpe?g|webp|gif)$/.test(pathname)) {
    return 'private, max-age=300, must-revalidate';
  }
  return 'private, no-store';
}
