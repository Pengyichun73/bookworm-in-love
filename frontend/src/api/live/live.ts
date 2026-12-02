import Service from '../../utils/request'
import { CreateLiveInterfaceRes, LiveInterfaceRes, LiveMicRequestInterface, LiveScheduleInterfaceRes, LiveTagInterfaceRes } from "./interfaces"


class CateGory extends Service {

  /**
   * @description 获取直播间列表
   */
  getLiveList() {
    return this.get<LiveInterfaceRes[]>({
      url: `/api/live/liveRoom/findLiveList`
    })
  }
  /**
   * @description 根据id获取直播间信息
   * @param  {string | number} id 直播间id
   */
  getLiveInfo(id: string | number) {
    return this.get<LiveInterfaceRes>({
      url: `/api/live/liveRoom/getById/${id}`
    })
  }
  /**
   * @description 根据直播标签列表
   */
  getLiveTagList() {
    return this.get<LiveTagInterfaceRes[]>({
      url: `/api/live/liveTag/findAllLiveTag`
    })
  }
  /**
   * @description 获取当前用户的直播间
   */
  getCurrentLiveRoom() {
    return this.get<LiveInterfaceRes>({
      url: `/api/live/liveRoom/getCurrentLive`
    })
  }
  /**
   * @description 创建直播间
   */
  createLiveRoom(data: CreateLiveInterfaceRes) {
    return this.post<LiveInterfaceRes>({
      url: `/api/live/liveRoom/saveLiveRoom`,
      data
    })
  }
  /**
   * @description 今日直播排期
   */
  getTodaySchedule() {
    return this.get<LiveScheduleInterfaceRes[]>({
      url: `/api/live/liveRoom/schedule/today`
    })
  }
  /**
   * @description 当前登录用户id，用于在聊天连接建立前识别房主视角
   */
  getCurrentUserId() {
    return this.get<number | null>({
      url: `/api/live/liveRoom/currentUserId`
    })
  }
  /**
   * @description 关注主播
   */
  followHost(hostId: number) {
    return this.post<boolean>({
      url: `/api/live/follow/${hostId}`
    })
  }
  /**
   * @description 取消关注主播
   */
  unfollowHost(hostId: number) {
    return this.delete<boolean>({
      url: `/api/live/follow/${hostId}`
    })
  }
  /**
   * @description 是否已关注主播
   */
  getFollowStatus(hostId: number) {
    return this.get<boolean>({
      url: `/api/live/follow/status/${hostId}`
    })
  }
  /**
   * @description 申请连麦
   */
  applyMic(roomId: number) {
    return this.post<LiveMicRequestInterface>({
      url: `/api/live/mic/apply/${roomId}`
    })
  }
  /**
   * @description 主播处理连麦申请
   */
  handleMic(requestId: number, approve: boolean) {
    return this.post<LiveMicRequestInterface>({
      url: `/api/live/mic/handle/${requestId}?approve=${approve}`
    })
  }
  /**
   * @description 我的连麦申请状态
   */
  getCurrentMic(roomId: number) {
    return this.get<LiveMicRequestInterface | null>({
      url: `/api/live/mic/current/${roomId}`
    })
  }
  /**
   * @description 待处理连麦申请
   */
  getPendingMic(roomId: number) {
    return this.get<LiveMicRequestInterface[]>({
      url: `/api/live/mic/pending/${roomId}`
    })
  }


}

export const liveService = new CateGory()
