import Service from "../../utils/request"
import type { RequestSession } from '../../utils/request'
import {
  AlbumDetailInterface,
  AlbumInfoInterface,
  AlbumInfoListInterface,
  CollectTrackInterface,
  HistoryTrackInterface,
  PageResponseInterface,
  TrackStaVoInterface,
  QueryTrackInterface,
  SubscribeAlbumsInterface,
  TrackInfoInterface,
  TrackDetailInterface,
  TrackInfoListInterface,
  TrackInterface,
  WorksInfoPageInterface,
  ProcessParams
} from "../albums/interfaces"
import type { ContentVisualFields, ListeningProgressMetadata } from './interfaces'

class CateGory extends Service {
  getTrackDetail(id: number, options: { session?: RequestSession; signal?: AbortSignal } = {}) {
    return this.get<TrackDetailInterface>({ url: `/api/album/trackInfo/detail/${id}`, ...options })
  }
  getPurchases(page: number, size: number) {
    return this.get<PageResponseInterface<{ itemType: string; albumId: number; itemId: number; orderNo: string; purchasedAt: string; title: string; available: boolean }[]>>({
      url: `/api/user/userInfo/purchases/${page}/${size}`,
    })
  }
  /**
   * @description 新增专辑
   * @param {AlbumInfoInterface} albumInfo
   * @return {*}
   * @docs http://139.198.163.91:8501/doc.html
   */
  addAlbum(albumInfo: AlbumInfoInterface) {
    return this.post<number>({
      url: `/api/album/albumInfo/saveAlbumInfo`,
      data: albumInfo,
    })
  }
  /**
   * @description 修改
   * @param {AlbumInfoInterface} albumInfo
   * @return {*}
   * @docs http://139.198.163.91:8501/doc.html
   */
  editAlbum(albumInfo: AlbumInfoInterface) {
    return this.put({
      url: `/api/album/albumInfo/updateAlbumInfo/${albumInfo.id}`,
      data: albumInfo,
    })
  }
  /**
   * @description: 获取专辑信息
   * @param {number} id 专辑id
   * @return {*}
   * @docs http://139.198.163.91:8501/doc.html
   */
  getAlbumInfo(id: number, options: { session?: RequestSession; signal?: AbortSignal } = {}) {
    return this.get<AlbumInfoInterface>({
      url: `/api/album/albumInfo/getAlbumInfo/${id}`,
      ...options,
    })
  }
  /**
   * @description: 删除专辑信息
   * @param {number} id 专辑id
   * @return {*}
   * @docs http://139.198.163.91:8501/doc.html
   */
  deleteAlbumInfo(id: number) {
    return this.delete({
      url: `/api/album/albumInfo/removeAlbumInfo/${id}`,
    })
  }
  /**
   * @description: 获取声音信息
   * @param {number} id 声音id
   * @return {*}
   * @docs http://139.198.163.91:8501/doc.html
   */
  getTrackInfo(id: number, options: { session?: RequestSession; signal?: AbortSignal } = {}) {
    return this.get<TrackInfoInterface>({
      url: `/api/album/trackInfo/getTrackInfo/${id}`,
      ...options,
    })
  }

  getPlayback(id: number, signal?: AbortSignal, session?: RequestSession) {
    return this.get<ContentVisualFields & { trackId: number; mediaUrl: string; mediaDuration: number; coverUrl?: string | null }>({
      url: `/api/album/trackInfo/play/${id}`,
      signal,
      session,
    })
  }
  /**
   * @description: 删除声音信息
   * @param {number} id 声音id
   * @return {*}
   * @docs http://139.198.163.91:8501/doc.html
   */
  deleteTrackInfo(id: number) {
    return this.delete({
      url: `/api/album/trackInfo/removeTrackInfo/${id}`,
    })
  }
  /**
   * @description: 获取当前用户的分页专辑列表
   * @param {WorksInfoPageInterface} albumInfoPage
   * @return {*}
   */
  getAlbumList(albumInfoPage:WorksInfoPageInterface) {
    return this.post<PageResponseInterface<AlbumInfoListInterface[]>>({
      url: `/api/album/albumInfo/findUserAlbumPage/${albumInfoPage.page}/${albumInfoPage.limit}`,
      data:albumInfoPage
    })
  }
  // 获取所有的专辑列表
  /**
   * @description: 获取所有的专辑列表
   * @return {*}
   */
  getAllAlbumList() {
    return this.get<AlbumInfoListInterface[]>({
      url: `/api/album/albumInfo/findUserAllAlbumList`,
    })
  }
  /**
   * @description: 新增声音信息
   * @param {TrackInfoInterface} trackInfo
   * @return {*}
   */
  addTrackInfo(trackInfo: TrackInfoInterface, signal?: AbortSignal) {
    return this.post<number>({
      url: `/api/album/trackInfo/saveTrackInfo`,
      data: trackInfo,
      signal,
    })
  }
  /**
   * @description: 修改声音信息
   * @param {TrackInfoInterface} trackInfo
   * @return {*}
   */
  editTrackInfo(trackInfo: TrackInfoInterface) {
    return this.put({
      url: `/api/album/trackInfo/updateTrackInfo/${trackInfo.id}`,
      data: trackInfo,
    })
  }
  /**
   * @description: 获取当前用户声音分页列表
   * @param {WorksInfoPageInterface} trackListInfoPage
   * @return {*}
   */
  getTrackList(trackListInfoPage:WorksInfoPageInterface, options: { session?: RequestSession; signal?: AbortSignal } = {}) {
    return this.post<PageResponseInterface<TrackInfoListInterface[]>>({
      url: `/api/album/trackInfo/findUserTrackPage/${trackListInfoPage.page}/${trackListInfoPage.limit}`,
      data:trackListInfoPage,
      ...options,
    })
  }
  /**
   * @description: 获取专辑详情
   * @param {number | string} albumId
   * @return {*}
   */
  getAlbumDetail(albumId: number | string, options: { session?: RequestSession; signal?: AbortSignal } = {}) {
    return this.get<AlbumDetailInterface>({
      url: `/api/search/albumInfo/${albumId}`,
      ...options,
    })
  }
  /**
   * @description: 获取专辑声音分页列表
   * @param {QueryTrackInterface} trackListInfoPage
   * @return {*}
   */
  getAlbumTrackList(trackListInfoPage:QueryTrackInterface, signal?: AbortSignal) {
    return this.get<PageResponseInterface<TrackInterface[]>>({
      url: `/api/album/trackInfo/findAlbumTrackPage/${trackListInfoPage.albumId}/${trackListInfoPage.page}/${trackListInfoPage.limit}`,
      signal,
    })
  }

/**
 * @description: 获取声音统计信息
 * @param {QueryTrackInterface} trackListInfoPage
 * @returns {*}
 */
getTrackStaVo(trackId: number) {
  return this.get<TrackStaVoInterface>({
    url: `/api/album/trackInfo/getTrackStatVo/${trackId}`
  })
}
  /**
   * @description 获取订阅专辑分页列表
   * @param  { page: number, limit: number } pageInfo 分页信息
   */
  getSubscribeAlbums(pageInfo: { page: number, limit: number }) {
    return this.get<PageResponseInterface<SubscribeAlbumsInterface[]>>({
      url: `/api/user/userInfo/findUserSubscribePage/${pageInfo.page}/${pageInfo.limit}`,
    })
  }
  /**
   * @description 获取收藏分页列表
   * @param  { page: number, limit: number } pageInfo 分页信息
   */
  getCollectTrack(pageInfo: { page: number, limit: number }) {
    return this.get<PageResponseInterface<CollectTrackInterface>>({
      url: `/api/user/userInfo/findUserCollectPage/${pageInfo.page}/${pageInfo.limit}`,
    })
  }
  /**
   * @description 获取历史声音分页列表
   * @param  { page: number, limit: number } pageInfo 分页信息
   */
  getHistoryTrack(pageInfo: { page: number, limit: number }) {
    return this.get<PageResponseInterface<HistoryTrackInterface>>({
      url: `/api/user/userListenProcess/findUserPage/${pageInfo.page}/${pageInfo.limit}`,
    })
  }
  /**
   * @description 设置订阅专辑状态（幂等）
   */
  setSubscribeAlbum(albumId: number, subscribed: boolean) {
    return this.get({
      url: `/api/user/userInfo/subscribe/${albumId}/${subscribed}`,
    })
  }
  /**
   * @description 是否订阅专辑
   */
  isSubscribeAlbum(albumId: number) {
    return this.get({
      url: `/api/user/userInfo/isSubscribe/${albumId}`,
    })
  }

  /**
   * @description 收藏声音
   */
  collectTrack(trackId: number) {
    return this.get({
      url: `/api/user/userInfo/collect/${trackId}`,
    })
  }

  /**
   * @description 是否收藏声音
   */
  isCollectTrack(trackId: number) {
    return this.get({
      url: `/api/user/userInfo/isCollect/${trackId}`,
    })
  }
  /**
   * @description 根据id删除播放历史
   */
  deleteHistoryTrack(id: number) {
    return this.delete({
      url: `/api/user/userListenProcess/delete/${id}`,
    })
  }
  /**
   * @description 获取排行榜单列表
   */
  findRankingList(category1Id: number , dimension: string) {
    return this.get({
      url: `/api/search/albumInfo/findRankingList/${category1Id}/${dimension}`,
    })
  }

  /**
   * @description: 获取最近的一次播放历史
   * @returns {*}
   */
  getLatelyTrack(options: { session?: RequestSession; signal?: AbortSignal } = {}) {
    return this.get<ListeningProgressMetadata | null>({
      url: '/api/user/userListenProcess/getLatelyTrack',
      ...options,
    })
  }

  /**
   * @description: 更新播放进度
   * @returns {*}
   */
  updateListenProcess(data: ProcessParams, keepalive = false, options: { session?: RequestSession; signal?: AbortSignal } = {}) {
    return this.post({
      url: '/api/user/userListenProcess/updateListenProcess',
      keepalive,
      session: options.session,
      signal: options.signal,
      data,
      loading:false
    })
  }

  /**
   * @description: 获取声音的上次跳出时间
   * @returns {*}
   */
  getTrackBreakSecond(trackId: number) {
    return this.get<number>({
      url: `/api/user/userListenProcess/getTrackBreakSecond/${trackId}`,
    })
  }

  getTrackProgress(trackId: number, options: { session?: RequestSession; signal?: AbortSignal } = {}) {
    return this.get<ListeningProgressMetadata | null>({
      url: `/api/user/userListenProcess/getTrackBreakSecond/${trackId}`,
      data: { includeMetadata: true },
      ...options,
    })
  }

}
export const albumsService = new CateGory()
