/* oxlint-disable react/only-export-components, react/set-state-in-effect */
import {
  createContext,
  useContext,
  useEffect,
  useEffectEvent,
  useRef,
  useState,
  type ReactNode,
} from 'react'
import { streamUrl, subsonic } from '../lib/subsonic'
import { resolveDuration } from '../lib/playback'
import type { Song } from '../types'
import { useServers } from './ServerContext'

interface PlayerContextValue {
  current: Song | null
  queue: Song[]
  queueIndex: number
  playing: boolean
  loading: boolean
  currentTime: number
  duration: number
  error: string | null
  playQueue: (songs: Song[], startIndex?: number) => void
  toggle: () => void
  next: () => void
  previous: () => void
  seek: (time: number) => void
}

const PlayerContext = createContext<PlayerContextValue | null>(null)

export function PlayerProvider({ children }: { children: ReactNode }) {
  const { activeServer } = useServers()
  const audioRef = useRef<HTMLAudioElement | null>(null)
  const scrobbledRef = useRef(false)
  const mp3FallbackRef = useRef(false)
  const [queue, setQueue] = useState<Song[]>([])
  const [queueIndex, setQueueIndex] = useState(-1)
  const [playing, setPlaying] = useState(false)
  const [loading, setLoading] = useState(false)
  const [currentTime, setCurrentTime] = useState(0)
  const [duration, setDuration] = useState(0)
  const [error, setError] = useState<string | null>(null)
  const current = queue[queueIndex] ?? null

  const next = () => setQueueIndex((index) => (index + 1 < queue.length ? index + 1 : index))
  const previous = () => {
    const audio = audioRef.current
    if (audio && audio.currentTime > 5) audio.currentTime = 0
    else setQueueIndex((index) => Math.max(0, index - 1))
  }

  const onAudioTime = useEffectEvent((audio: HTMLAudioElement) => {
    setCurrentTime(audio.currentTime)
    const trackDuration = resolveDuration(audio.duration, current?.duration)
    const threshold = trackDuration > 0 ? Math.min(240, trackDuration / 2) : 240
    if (!scrobbledRef.current && activeServer && current && audio.currentTime >= threshold) {
      scrobbledRef.current = true
      void subsonic.scrobble(activeServer, current.id, true).catch(() => undefined)
    }
  })

  const onAudioEnded = useEffectEvent(() => {
    setQueueIndex((index) => (index + 1 < queue.length ? index + 1 : index))
  })

  const onAudioDuration = useEffectEvent((audio: HTMLAudioElement) => {
    setDuration(resolveDuration(audio.duration, current?.duration))
  })

  const failPlayback = useEffectEvent(() => {
    setError('This track could not be played.')
    setLoading(false)
    setPlaying(false)
  })

  const retryAsMp3 = useEffectEvent((audio: HTMLAudioElement) => {
    if (mp3FallbackRef.current || !activeServer || !current) return false

    mp3FallbackRef.current = true
    setError(null)
    setLoading(true)
    const fallbackUrl = streamUrl(activeServer, current, 'mp3')
    audio.src = fallbackUrl
    void audio.play().catch((reason: unknown) => {
      if (audio.src !== fallbackUrl || (reason instanceof DOMException && reason.name === 'AbortError')) return
      failPlayback()
    })
    return true
  })

  const handlePlayRejection = useEffectEvent((audio: HTMLAudioElement, expectedUrl: string, reason: unknown) => {
    if (audio.src !== expectedUrl || (reason instanceof DOMException && reason.name === 'AbortError')) return
    if (reason instanceof DOMException && reason.name === 'NotSupportedError' && retryAsMp3(audio)) return
    failPlayback()
  })

  const onAudioError = useEffectEvent((audio: HTMLAudioElement) => {
    if (audio.error?.code === 4 && retryAsMp3(audio)) return
    failPlayback()
  })

  useEffect(() => {
    const audio = new Audio()
    audio.preload = 'metadata'
    audioRef.current = audio

    const onTime = () => {
      onAudioTime(audio)
    }
    const onDuration = () => onAudioDuration(audio)
    const onPlaying = () => {
      setPlaying(true)
      setLoading(false)
    }
    const onPause = () => setPlaying(false)
    const onWaiting = () => setLoading(true)
    const onError = () => onAudioError(audio)
    const onEnded = () => onAudioEnded()

    audio.addEventListener('timeupdate', onTime)
    audio.addEventListener('durationchange', onDuration)
    audio.addEventListener('playing', onPlaying)
    audio.addEventListener('pause', onPause)
    audio.addEventListener('waiting', onWaiting)
    audio.addEventListener('error', onError)
    audio.addEventListener('ended', onEnded)
    return () => {
      audio.pause()
      audio.removeAttribute('src')
    }
  }, []) // The audio element lives for the lifetime of the app.

  useEffect(() => {
    const audio = audioRef.current
    if (!audio || !activeServer || !current) return
    scrobbledRef.current = false
    mp3FallbackRef.current = false
    setCurrentTime(0)
    setDuration(current.duration ?? 0)
    setError(null)
    setLoading(true)
    const originalUrl = streamUrl(activeServer, current)
    audio.src = originalUrl
    void subsonic.scrobble(activeServer, current.id, false).catch(() => undefined)
    void audio.play().catch((reason: unknown) => handlePlayRejection(audio, originalUrl, reason))

    if ('mediaSession' in navigator && typeof MediaMetadata !== 'undefined') {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: current.title,
        artist: current.artist,
        album: current.album,
      })
    }
  }, [activeServer, current])

  useEffect(() => {
    const audio = audioRef.current
    audio?.pause()
    if (audio) audio.removeAttribute('src')
    setQueue([])
    setQueueIndex(-1)
    setCurrentTime(0)
    setDuration(0)
    setError(null)
  }, [activeServer?.id])

  const playQueue = (songs: Song[], startIndex = 0) => {
    if (!songs.length) return
    setQueue(songs)
    setQueueIndex(Math.min(Math.max(startIndex, 0), songs.length - 1))
  }

  const toggle = () => {
    const audio = audioRef.current
    if (!audio || !current) return
    if (audio.paused) {
      const expectedUrl = audio.src
      setError(null)
      setLoading(true)
      void audio.play().catch((reason: unknown) => {
        if (audio.src !== expectedUrl || (reason instanceof DOMException && ['AbortError', 'NotSupportedError'].includes(reason.name))) return
        setError('This track could not be played.')
        setLoading(false)
        setPlaying(false)
      })
    }
    else audio.pause()
  }

  const seek = (time: number) => {
    if (audioRef.current) audioRef.current.currentTime = time
  }

  return (
    <PlayerContext.Provider
      value={{
        current,
        queue,
        queueIndex,
        playing,
        loading,
        currentTime,
        duration,
        error,
        playQueue,
        toggle,
        next,
        previous,
        seek,
      }}
    >
      {children}
    </PlayerContext.Provider>
  )
}

export function usePlayer() {
  const context = useContext(PlayerContext)
  if (!context) throw new Error('usePlayer must be used inside PlayerProvider')
  return context
}
