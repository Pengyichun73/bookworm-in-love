import Service from '../../utils/request'
import type { RequestSession } from '../../utils/request'
import {
  LoginResponseInterface,
  OAuthAuthorizeResponse,
  OAuthProviderStatus,
  PasswordUpdatePayload,
  UpdateUserInfoInterface,
  UserInfoInterface,
  ProfileOverview,
  ProfileListen,
  WebLoginPayload,
  WebRegisterPayload,
} from './interfaces'

class UserApi extends Service {
  getProfileOverview(options: { session?: RequestSession; signal?: AbortSignal } = {}) {
    return this.get<ProfileOverview>({ url: '/api/user/profile/overview', ...options })
  }
  getCloudListens(page: number, size: number) {
    return this.get<{ records: ProfileListen[]; total: number; pages: number }>({ url: `/api/user/profile/listens/${page}/${size}` })
  }

  getCloudCollections(page: number, size: number) {
    return this.get<{ records: { albumId: number; trackId: number; trackTitle: string; coverUrl: string | null; createTime: string }[]; total: number; pages: number }>({ url: `/api/user/userInfo/findUserCollectPage/${page}/${size}` })
  }

  register(payload: WebRegisterPayload) {
    return this.post<LoginResponseInterface>({
      url: '/api/user/auth/register',
      data: payload,
    })
  }

  login(payload: WebLoginPayload) {
    return this.post<LoginResponseInterface>({
      url: '/api/user/auth/login',
      data: payload,
    })
  }

  logout() {
    return this.post<void>({
      url: '/api/user/auth/logout',
    })
  }

  getUserInfo() {
    return this.get<UserInfoInterface>({
      url: '/api/user/auth/me',
    })
  }

  updateUserInfo(userInfo: UpdateUserInfoInterface) {
    return this.post<UserInfoInterface>({
      url: '/api/user/auth/profile',
      data: userInfo,
    })
  }

  changePassword(payload: PasswordUpdatePayload) {
    return this.post<LoginResponseInterface>({
      url: '/api/user/auth/password',
      data: payload,
    })
  }

  getOAuthProviders() {
    return this.get<OAuthProviderStatus[]>({
      url: '/api/user/auth/oauth/providers',
    })
  }

  getOAuthAuthorizeUrl(provider: string) {
    return this.get<OAuthAuthorizeResponse>({
      url: `/api/user/auth/oauth/${encodeURIComponent(provider)}/authorize`,
    })
  }


  getMcpConsent(request: string) { return this.get<{ clientId: string; requestedScopes: string[]; availableScopes: string[]; expiresInSeconds: number }>({ url: `/api/user/mcp/oauth/consent?request=${encodeURIComponent(request)}` }) }
  approveMcpConsent(request: string, scopes: string[]) { const data = new URLSearchParams({ request }); scopes.forEach(scope => data.append('scopes', scope)); return this.post<{ redirect: string }>({ url: '/api/user/mcp/oauth/approve', data, headers: { 'Content-Type': 'application/x-www-form-urlencoded' } }) }
  getMcpLibraryPreview(previewId: string) { return this.get<Record<string, unknown>>({ url: `/api/user/mcp/confirm/${encodeURIComponent(previewId)}` }) }
  getMcpConnections() { return this.get<Array<{ family: string; clientId: string; scopes: string[]; createdAt?: string }>>({ url: '/api/user/mcp/oauth/connections' }) }
  revokeMcpConnection(family?: string) { const data = new URLSearchParams(); if (family) data.set('family', family); else data.set('all', 'true'); return this.post<void>({ url: '/api/user/mcp/oauth/connections/revoke', data, headers: { 'Content-Type': 'application/x-www-form-urlencoded' } }) }
  revokeMcpScopes(family: string, scopes: string[]) { const data = new URLSearchParams({ family }); scopes.forEach(scope => data.append('scopes', scope)); return this.post<void>({ url: '/api/user/mcp/oauth/connections/scopes', data, headers: { 'Content-Type': 'application/x-www-form-urlencoded' } }) }
  getMcpKeys() { return this.get<Array<{ id: string; name: string; prefix: string; scopes: string[]; createdAt?: string }>>({ url: '/api/user/mcp/oauth/keys' }) }
  createMcpKey(name: string, scopes: string[]) { const data = new URLSearchParams({ name }); scopes.forEach(scope => data.append('scopes', scope)); return this.post<{ id: string; name: string; prefix: string; secret: string; scopes: string[] }>({ url: '/api/user/mcp/oauth/keys', data, headers: { 'Content-Type': 'application/x-www-form-urlencoded' } }) }
  revokeMcpKey(keyId: string) { return this.post<void>({ url: '/api/user/mcp/oauth/keys/revoke', data: new URLSearchParams({ keyId }), headers: { 'Content-Type': 'application/x-www-form-urlencoded' } }) }
    approveMcpLibraryPreview(previewId: string) { return this.post<Record<string, unknown>>({ url: `/api/user/mcp/confirm/${encodeURIComponent(previewId)}` }) }

  completeOAuthCallback(provider: string, code: string, state: string) {
    return this.post<LoginResponseInterface>({
      url: `/api/user/auth/oauth/${encodeURIComponent(provider)}/callback`,
      data: { code, state },
    })
  }
}

export const user = new UserApi()
