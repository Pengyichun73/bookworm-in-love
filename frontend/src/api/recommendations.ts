export interface OfficialPlaylistTrack {
  rank: number
  trackId: number
  albumId: number
  title: string
  albumTitle: string
  coverUrl: string | null
  categoryName: string
  reason: string
  path: string
}

export interface OfficialPlaylist {
  kind: 'daily' | 'radar' | 'style'
  title: string
  basis: 'personal' | 'public-heat' | 'insufficient'
  explanation: string
  category3Id: number | null
  categoryName: string | null
  periodKey: string
  generatedAt: string
  refreshed: boolean
  refreshAvailable: boolean
  examinedListens: number
  tracks: OfficialPlaylistTrack[]
}

export interface OfficialStyleOption {
  category3Id: number
  name: string
  category1Name: string
  publicTrackCount: number
}
