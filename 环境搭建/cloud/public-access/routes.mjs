const routes = [
  ['GET', '/api/user/certifications/(?:me|review|public/[0-9]+)'],
  ['POST', '/api/user/certifications/(?:me|review/[0-9]+)'],
  ['GET', '/api/user/creators(?:/[0-9]+(?:/(?:albums|tracks))?)?'],
  ['GET', '/api/user/creators/tracks/search'],
  ['GET', '/api/user/bookshelves'],
  ['GET', '/api/user/userInfo/preferences'],
  ['PUT', '/api/user/userInfo/preferences'],
  ['PUT', '/api/user/bookshelves'],
  ['GET', '/api/user/userInfo/purchases/[0-9]+/[0-9]+'],
  ['GET', '/api/user/auth/(me|oauth/providers)'],
  ['GET', '/api/user/profile/overview'],
  ['GET', '/api/user/recommendations/styles'],
  ['GET', '/api/user/recommendations/(?:daily|radar)'],
  ['POST', '/api/user/recommendations/(?:daily|radar)/refresh'],
  ['GET', '/api/user/recommendations/style/[0-9]+'],
  ['POST', '/api/user/recommendations/style/[0-9]+/refresh'],
  ['GET', '/api/user/profile/listens/[0-9]+/[0-9]+'],
  ['GET', '/api/user/listening/statistics'],
  ['POST', '/api/user/listening/events'],
  ['DELETE', '/api/user/listening/statistics'],
  ['GET', '/api/user/study/(?:progress/[0-9]+|attempts|requests/[a-zA-Z0-9_-]+|reviews|statistics|overview)'],
  ['PUT', '/api/user/study/(?:progress/[0-9]+|reviews)'],
  ['POST', '/api/user/study/(?:attempts|sync)'],
  ['DELETE', '/api/user/study/(?:reviews/[a-fA-F0-9]{24}|records)'],
  ['POST', '/api/user/auth/(register|login|logout|profile|password)'],
  ['POST', '/api/user/searchOutbox/[0-9]+/replay'],
  ['GET', '/api/album/category/getBaseCategoryList(?:/[0-9]+)?'],
  ['GET', '/api/album/category/(findAttribute|findTopBaseCategory3)/[0-9]+'],
  ['GET', '/api/search/albumInfo/(?:[0-9]+|channel/[0-9]+|completeSuggest/[^/]+|findRankingList/[0-9]+/[^/]+)'],
  ['POST', '/api/search/albumInfo'],
  ['POST', '/api/search/admin/failures/replay-one'],
  ['GET', '/api/album/albumInfo/(?:getAlbumInfo/[0-9]+|findUserAllAlbumList)'],
  ['POST', '/api/album/albumInfo/(?:saveAlbumInfo|findUserAlbumPage/[0-9]+/[0-9]+)'],
  ['PUT', '/api/album/albumInfo/updateAlbumInfo/[0-9]+'],
  ['DELETE', '/api/album/albumInfo/removeAlbumInfo/[0-9]+'],
  ['GET', '/api/album/trackInfo/(?:detail|getTrackInfo|play|getTrackStatVo|findUserTrackPaidList)/[0-9]+'],
  ['GET', '/api/album/trackInfo/findAlbumTrackPage/[0-9]+/[0-9]+/[0-9]+'],
  ['GET', '/api/album/trackInfo/uploadResult'],
  ['POST', '/api/album/trackInfo/(?:saveTrackInfo|uploadTrack|findUserTrackPage/[0-9]+/[0-9]+)'],
  ['PUT', '/api/album/trackInfo/updateTrackInfo/[0-9]+'],
  ['PUT', '/api/album/trackInfo/[0-9]+/canvas'],
  ['DELETE', '/api/album/trackInfo/removeTrackInfo/[0-9]+'],
  ['POST', '/api/album/fileUpload'],
  ['POST', '/api/album/fileUpload/canvas'],
  ['POST', '/api/album/avatarUpload'],
  ['POST', '/api/album/heroUpload'],
  ['GET', '/api/user/userInfo/(?:findUserSubscribePage|findUserCollectPage)/[0-9]+/[0-9]+'],
  ['GET', '/api/user/userInfo/subscribe/[0-9]+/(?:true|false)'],
  ['GET', '/api/user/userInfo/(?:isSubscribe|collect|isCollect)/[0-9]+'],
  ['GET', '/api/user/userListenProcess/(?:findUserPage/[0-9]+/[0-9]+|getLatelyTrack|getTrackBreakSecond/[0-9]+)'],
  ['DELETE', '/api/user/userListenProcess/delete/[0-9]+'],
  ['POST', '/api/user/userListenProcess/updateListenProcess'],
  ['GET', '/api/user/vipServiceConfig/findAll'],
  ['GET', '/api/account/userAccount/(?:summary|getAvailableAmount|findUserConsumePage/[0-9]+/[0-9]+|findUserRechargePage/[0-9]+/[0-9]+)'],
  ['GET', '/api/order/orderInfo/(?:findUserPage/[0-9]+/[0-9]+|getOrderInfo/[a-zA-Z0-9_-]+|balanceStatus/[a-zA-Z0-9_-]+)'],
  ['POST', '/api/order/orderInfo/(?:trade|submitOrder)'],
  ['GET', '/api/order/orderInfo/balanceResult/[a-zA-Z0-9_-]{1,64}'],
  ['GET', '/api/comment/findCommentPage/[0-9]+/[0-9]+/[0-9]+/[0-9]+'],
  ['GET', '/api/comment/replies/[0-9]+/[a-zA-Z0-9_-]+/[0-9]+/[0-9]+'],
  ['POST', '/api/comment/save'],
  ['PUT', '/api/comment/praise/[0-9]+/[a-zA-Z0-9_-]+'],
  ['DELETE', '/api/comment/remove/[0-9]+/[a-zA-Z0-9_-]+'],
  ['POST', '/api/ai/(chat(?:/(?:stream|cancel))?|feedback)'],
  ['GET', '/api/ai/chat/result'],
  ['GET', '/api/ai/sessions(?:/[A-Za-z0-9_-]{1,100}/(?:messages|questions))?'],
  ['POST', '/api/ai/sessions/[A-Za-z0-9_-]{1,100}/answers/[a-fA-F0-9]{32}/continue'],
  ['DELETE', '/api/ai/feedback/[a-fA-F0-9]{32}'],
  ['DELETE', '/api/ai/sessions/[A-Za-z0-9_-]{1,100}'],
  ['GET', '/api/album/transcripts/tracks/[0-9]+(?:/submissions)?'],
  ['POST', '/api/album/transcripts/tracks/[0-9]+'],
  ['GET', '/api/album/transcripts/revisions/[0-9]+'],
  ['POST', '/api/album/transcripts/revisions/[0-9]+/review'],
  ['GET', '/oauth/(?:\\.well-known/oauth-authorization-server|jwks|authorize|consent)'],
  ['POST', '/oauth/(?:approve|token|revoke)'],
  ['GET', '/api/user/mcp/oauth/consent'],
  ['POST', '/api/user/mcp/oauth/approve'],
  ['GET', '/api/user/mcp/oauth/connections'],
  ['POST', '/api/user/mcp/oauth/connections/(?:revoke|scopes)'],
  ['GET', '/api/user/mcp/oauth/keys'],
  ['POST', '/api/user/mcp/oauth/keys'],
  ['POST', '/api/user/mcp/oauth/keys/revoke'],
  ['GET', '/api/user/mcp/confirm/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}'],
  ['POST', '/api/user/mcp/confirm/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}'],
].map(([method, expression]) => ({ method, pattern: new RegExp(`^${expression}$`) }));

export const maximumRequestBytes = 100 * 1024 * 1024;

export function classifyRequest(method, pathname) {
  let decoded;
  try { decoded = decodeURIComponent(pathname); } catch { return null; }
  if (decoded.includes('%') || /[\\\u0000-\u0020\u007f]/.test(decoded)
    || decoded.includes('//') || decoded.split('/').some(segment => segment === '.' || segment === '..')) return null;
  if (decoded.startsWith('/media/tingshu/')) {
    if (!['GET', 'HEAD'].includes(method) || decoded.endsWith('/')) return null;
    return { kind: 'media', upstreamPath: pathname, originPath: pathname.slice('/media'.length) };
  }
  const apiPath = decoded.startsWith('/backend/api/') ? decoded.slice('/backend'.length) : decoded;
  if (!routes.some(route => route.method === method && route.pattern.test(apiPath))) return null;
  const upstreamPath = pathname.startsWith('/backend/api/') ? pathname.slice('/backend'.length) : pathname;
  return { kind: 'api', upstreamPath, originPath: upstreamPath };
}

export function businessHeaders(incoming) {
  const headers = new Headers();
  for (const name of ['accept', 'accept-language', 'content-type', 'token', 'refreshtoken', 'range', 'if-range', 'if-none-match', 'if-modified-since']) {
    const value = incoming.get(name);
    if (value !== null) headers.set(name, value);
  }
  return headers;
}
