import Service from '../utils/request'
import type { OfficialPlaylist, OfficialStyleOption } from './recommendations'

class RecommendationApi extends Service {
  styles() { return this.get<OfficialStyleOption[]>({ url: '/api/user/recommendations/styles' }) }
  daily() { return this.get<OfficialPlaylist>({ url: '/api/user/recommendations/daily' }) }
  radar() { return this.get<OfficialPlaylist>({ url: '/api/user/recommendations/radar' }) }
  style(category3Id: number) { return this.get<OfficialPlaylist>({ url: `/api/user/recommendations/style/${category3Id}` }) }
  refreshDaily() { return this.post<OfficialPlaylist>({ url: '/api/user/recommendations/daily/refresh' }) }
  refreshRadar() { return this.post<OfficialPlaylist>({ url: '/api/user/recommendations/radar/refresh' }) }
  refreshStyle(category3Id: number) { return this.post<OfficialPlaylist>({ url: `/api/user/recommendations/style/${category3Id}/refresh` }) }
}

export const recommendations = new RecommendationApi()
