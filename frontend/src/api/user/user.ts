import Service from '../../utils/request'
import {
  LoginResponseInterface,
  OAuthAuthorizeResponse,
  OAuthProviderStatus,
  PasswordUpdatePayload,
  UpdateUserInfoInterface,
  UserInfoInterface,
  WebLoginPayload,
  WebRegisterPayload,
} from './interfaces'

class UserApi extends Service {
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

  completeOAuthCallback(provider: string, code: string, state: string) {
    return this.post<LoginResponseInterface>({
      url: `/api/user/auth/oauth/${encodeURIComponent(provider)}/callback`,
      data: { code, state },
    })
  }
}

export const user = new UserApi()
