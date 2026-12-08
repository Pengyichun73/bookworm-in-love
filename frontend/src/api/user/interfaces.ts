// 从后台获取用户信息接口
export interface UserInfoInterface {
  id: number;
  username?: string;
  phoneMasked?: string;
  wxOpenId?: string;
  nickname: string;
  avatarUrl: string;
  heroBgUrl?: string | null;
  heroBgType?: 'image' | 'video' | null;
  intro?: string;
  isVip: number;
  vipExpireTime: string;
  hasPassword?: boolean;
  boundProviders?: string[];
  roles?: string[];
}
export interface ProfileListen {
  trackId: number; albumId: number; title: string; albumTitle: string; coverUrl: string | null;
  position: number | null; duration: number | null; updatedAt: string | null; available: boolean;
}
export interface ProfileOverview {
  counts: Record<'subscriptions' | 'collections' | 'listeningRecords' | 'purchases' | 'createdAlbums', number | null>;
  recentListens: ProfileListen[];
  publishedAlbums: { id: number; albumTitle: string; coverUrl: string | null; includeTrackCount: number; payType: string; priceType: string | null }[];
  unavailableSections: string[];
}
export interface LoginResponseInterface {
  token: string;
  refreshToken?: string;
  user?: UserInfoInterface;
  newlyCreated?: boolean;
}
export interface UpdateUserInfoInterface {
  heroBgUrl?: string | null;
  heroBgType?: 'image' | 'video' | null;
  avatarUrl?: string;
  nickname?: string;
  intro?: string;
}
export interface WebRegisterPayload {
  turnstileToken: string;
  account: string;
  password: string;
  confirmPassword?: string;
  nickname?: string;
}
export interface WebLoginPayload {
  turnstileToken: string;
  account: string;
  password: string;
}
export interface PasswordUpdatePayload {
  currentPassword?: string;
  newPassword: string;
  confirmPassword?: string;
}
export interface OAuthProviderStatus {
  provider: 'wechat' | 'qq' | string;
  name: string;
  configured: boolean;
  hint: string;
}
export interface OAuthAuthorizeResponse {
  provider: string;
  authorizeUrl: string;
  state: string;
  expireSeconds: number;
}
// 微信登陆返回信息接口
export interface WxLoginResponseInterface {
  openid: string;
}
// 微信登陆返回用户信息
export interface WechatUserInfoInterface {
  avatarUrl: string;
  city: string;
  country: string;
  gender: 0 | 1 | 2;
  language: string;
  nickName: string;
  province: string;
}
