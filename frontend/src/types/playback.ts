import type { WorkDetail } from './content'

export interface PlaybackVideoSource {
  id: number
  label: string
  width: number | null
  height: number | null
  videoCodec: string | null
  audioCodec: string | null
  defaultSource: boolean
  mimeType?: string | null
  streamUrl?: string | null
}

export interface PlaybackSubtitleTrack {
  id: number
  label: string
  language: string
  defaultTrack: boolean
}

export interface PlaybackEpisode {
  id: number
  seasonNumber: number
  episodeNumber: number
  title: string
  synopsis: string
  durationSeconds: number | null
  thumbnailUrl: string | null
  airDate: string | null
  videos: PlaybackVideoSource[]
  subtitles: PlaybackSubtitleTrack[]
}

export interface PlaybackPayload {
  work: WorkDetail
  episodes: PlaybackEpisode[]
}

export interface WatchProgress {
  episodeId: number
  positionSeconds: number
  durationSeconds: number
  updatedAt: string | null
}
