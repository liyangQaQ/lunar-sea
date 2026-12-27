import type { ApiEnvelope } from '@/types/content'
import type { PlaybackPayload, WatchProgress } from '@/types/playback'
import { http, isNotFound } from './http'

export class PlaybackUnavailableError extends Error {
  constructor(message = '这部作品暂时没有可播放的片源') {
    super(message)
    this.name = 'PlaybackUnavailableError'
  }
}

export async function getPlayback(slug: string): Promise<PlaybackPayload> {
  try {
    const { data } = await http.get<ApiEnvelope<PlaybackPayload>>(
      `/works/${encodeURIComponent(slug)}/playback`,
    )
    return data.data
  } catch (error) {
    if (isNotFound(error)) {
      throw new PlaybackUnavailableError()
    }
    throw error
  }
}

function mediaUrl(path: string): string {
  const base = String(http.defaults.baseURL ?? '/api/v1').replace(/\/+$/, '')
  return `${base}${path}`
}

export function getVideoStreamUrl(videoId: number): string {
  return mediaUrl(`/playback/videos/${videoId}/stream`)
}

export function getSubtitleUrl(subtitleId: number): string {
  return mediaUrl(`/playback/subtitles/${subtitleId}/vtt`)
}

export async function getWatchProgress(episodeId: number): Promise<WatchProgress | null> {
  const { data } = await http.get<ApiEnvelope<WatchProgress | null>>(
    `/account/progress/${episodeId}`,
  )
  return data.data
}

export async function saveWatchProgress(
  episodeId: number,
  positionSeconds: number,
  durationSeconds: number,
): Promise<WatchProgress> {
  const { data } = await http.put<ApiEnvelope<WatchProgress>>(
    `/account/progress/${episodeId}`,
    { positionSeconds, durationSeconds },
  )
  return data.data
}
