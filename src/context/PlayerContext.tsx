/* oxlint-disable react/only-export-components, react/set-state-in-effect */
import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useEffectEvent,
  useMemo,
  useReducer,
  useRef,
  useState,
  type Dispatch,
  type ReactNode,
} from 'react'
import { artworkUrl, streamUrl, subsonic } from '../lib/subsonic'
import { resolveDuration } from '../lib/playback'
import { createShuffleOrder, emptyQueue, MAX_UPCOMING_TRACKS, queueReducer, type QueueAction } from '../lib/queue'
import type { ServerProfile, Song } from '../types'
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
  repeatEnabled: boolean
  shuffleEnabled: boolean
  playQueue: (songs: Song[], startIndex?: number) => void
  addToQueue: (song: Song) => void
  playQueueIndex: (index: number) => void
  removeFromQueue: (index: number) => void
  moveInQueue: (index: number, direction: -1 | 1) => void
  toggle: () => void
  next: () => void
  previous: () => void
  seek: (time: number) => void
  clear: () => void
  clearUpcoming: () => void
  toggleRepeat: () => void
  toggleShuffle: () => void
}

interface QueuePlayerContextValue {
  current: Song | null
  queue: Song[]
  queueOccurrenceIds: string[]
  queueIndex: number
  playing: boolean
  repeatEnabled: boolean
  shuffleEnabled: boolean
  pendingCount: number
  toggleRepeat: () => void
  toggleShuffle: () => void
  dispatch: Dispatch<QueueAction>
}

const PlayerContext = createContext<PlayerContextValue | null>(null)
const QueuePlayerContext = createContext<QueuePlayerContextValue | null>(null)

export function PlayerProvider({ children, sourceUrl = streamUrl, mediaSessionControls = false, onMusicStart, audioBuffer }: {
  children: ReactNode
  sourceUrl?: (server: ServerProfile, song: Song, format?: 'mp3') => string
  mediaSessionControls?: boolean
  onMusicStart?: () => void
  audioBuffer?: {
    update: (server: ServerProfile, songs: Song[]) => void
    clear: () => void
  }
}) {
  const { activeServer } = useServers()
  const audioRef = useRef<HTMLAudioElement | null>(null)
  const scrobbledRef = useRef(false)
  const mp3FallbackRef = useRef(false)
  const pendingStartRef = useRef<{ songId: string; url: string } | null>(null)
  const [{ songs: queue, index: queueIndex, occurrenceIds: queueOccurrenceIds, shuffleEnabled, pendingSongs }, dispatchQueue] = useReducer(queueReducer, emptyQueue)
  const pendingCount = pendingSongs?.length ?? 0
  const [playing, setPlaying] = useState(false)
  const [loading, setLoading] = useState(false)
  const [currentTime, setCurrentTime] = useState(0)
  const [duration, setDuration] = useState(0)
  const [error, setError] = useState<string | null>(null)
  const [repeatEnabled, setRepeatEnabled] = useState(false)
  const current = queue[queueIndex] ?? null
  const currentOccurrenceId = queueOccurrenceIds[queueIndex] ?? null

  const primeSong = useCallback((song: Song) => {
    const audio = audioRef.current
    if (!mediaSessionControls || !audio || !activeServer) return
    const url = sourceUrl(activeServer, song)
    pendingStartRef.current = { songId: song.id, url }
    audio.src = url
    void audio.play().catch(() => undefined) // Called during the user's tap to unlock iOS media playback.
  }, [mediaSessionControls, activeServer, sourceUrl])

  const next = () => {
    if (queue[queueIndex + 1]) primeSong(queue[queueIndex + 1])
    dispatchQueue({ type: 'next', repeat: repeatEnabled })
  }
  const onRemoteNext = useEffectEvent(() => next())
  const previous = () => {
    const audio = audioRef.current
    if (audio && audio.currentTime > 5) audio.currentTime = 0
    else {
      if (queue[queueIndex - 1]) primeSong(queue[queueIndex - 1])
      dispatchQueue({ type: 'previous' })
    }
  }
  const onRemotePrevious = useEffectEvent(() => previous())

  const onAudioTime = useEffectEvent((audio: HTMLAudioElement) => {
    setCurrentTime(audio.currentTime)
    const trackDuration = resolveDuration(audio.duration, current?.duration)
    const threshold = trackDuration > 0 ? Math.min(240, trackDuration / 2) : 240
    if (!scrobbledRef.current && activeServer && current && audio.currentTime >= threshold) {
      scrobbledRef.current = true
      void subsonic.scrobble(activeServer, current.id, true).catch(() => undefined)
    }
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
    const fallbackUrl = sourceUrl(activeServer, current, 'mp3')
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

  const onAudioEnded = useEffectEvent(() => {
    if (!repeatEnabled) {
      if (queue[queueIndex + 1]) primeSong(queue[queueIndex + 1])
      dispatchQueue({ type: 'next' })
      return
    }

    const nextOccurrenceId = queueOccurrenceIds[queueIndex + 1] ?? currentOccurrenceId
    dispatchQueue({ type: 'next', repeat: true })
    if (nextOccurrenceId !== currentOccurrenceId) return

    const audio = audioRef.current
    if (!audio || !current) return
    scrobbledRef.current = false
    setCurrentTime(0)
    setDuration(resolveDuration(audio.duration, current.duration))
    setError(null)
    setLoading(true)
    audio.currentTime = 0
    if (activeServer) void subsonic.scrobble(activeServer, current.id, false).catch(() => undefined)
    const expectedUrl = audio.src
    void audio.play().catch((reason: unknown) => handlePlayRejection(audio, expectedUrl, reason))
  })

  const onAudioError = useEffectEvent((audio: HTMLAudioElement) => {
    if (audio.error?.code === 4 && retryAsMp3(audio)) return
    failPlayback()
  })

  useEffect(() => {
    const audio = new Audio()
    audio.preload = mediaSessionControls ? 'auto' : 'metadata'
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
      audio.removeEventListener('timeupdate', onTime)
      audio.removeEventListener('durationchange', onDuration)
      audio.removeEventListener('playing', onPlaying)
      audio.removeEventListener('pause', onPause)
      audio.removeEventListener('waiting', onWaiting)
      audio.removeEventListener('error', onError)
      audio.removeEventListener('ended', onEnded)
      audio.pause()
      audio.removeAttribute('src')
      audio.load()
    }
  }, [mediaSessionControls]) // The audio element lives for the lifetime of the app.

  useEffect(() => {
    const audio = audioRef.current
    if (!audio || !activeServer || !current) return
    scrobbledRef.current = false
    mp3FallbackRef.current = false
    setCurrentTime(0)
    setDuration(current.duration ?? 0)
    setError(null)
    setLoading(true)
    const pending = pendingStartRef.current
    const originalUrl = pending?.songId === current.id ? pending.url : sourceUrl(activeServer, current)
    pendingStartRef.current = null
    if (audio.src !== new URL(originalUrl, document.baseURI).href) audio.src = originalUrl
    audio.currentTime = 0 // A repeated playlist entry must start at the beginning, even with the same song URL.
    void subsonic.scrobble(activeServer, current.id, false).catch(() => undefined)
    void audio.play().catch((reason: unknown) => handlePlayRejection(audio, originalUrl, reason))

    if ('mediaSession' in navigator && typeof MediaMetadata !== 'undefined') {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: current.title,
        artist: current.artist,
        album: current.album,
        artwork: activeServer && (current.coverArt ?? current.albumId)
          ? [{ src: artworkUrl(activeServer, current.coverArt ?? current.albumId, 512) }]
          : [],
      })
    }
  }, [activeServer, current, currentOccurrenceId, sourceUrl])

  // Source changes are intentionally not triggered when a background fetch
  // completes: replacing a live streaming source would interrupt playback.
  useEffect(() => {
    if (!activeServer || !current) { audioBuffer?.clear(); return }
    audioBuffer?.update(activeServer, [
      current,
      queue[queueIndex + 1],
      queue[queueIndex - 1],
    ].filter((song): song is Song => Boolean(song)))
  }, [audioBuffer, activeServer, current, queue, queueIndex])

  useEffect(() => () => audioBuffer?.clear(), [audioBuffer])

  useEffect(() => {
    if (!mediaSessionControls || !current || !('mediaSession' in navigator)) return
    const session = navigator.mediaSession
    const handlers: Array<[MediaSessionAction, MediaSessionActionHandler]> = [
      ['play', () => { const audio = audioRef.current; if (audio?.paused) void audio.play().catch(() => undefined) }],
      ['pause', () => audioRef.current?.pause()],
      ['previoustrack', () => onRemotePrevious()],
      ['nexttrack', () => onRemoteNext()],
      ['seekto', (details) => { if (details.seekTime !== undefined && audioRef.current) audioRef.current.currentTime = details.seekTime }],
      ['seekbackward', (details) => { if (audioRef.current) audioRef.current.currentTime = Math.max(0, audioRef.current.currentTime - (details.seekOffset ?? 10)) }],
      ['seekforward', (details) => { if (audioRef.current) audioRef.current.currentTime += details.seekOffset ?? 30 }],
    ]
    for (const [action, handler] of handlers) {
      try { session.setActionHandler(action, handler) } catch { /* Unsupported on this browser. */ }
    }
    return () => {
      for (const [action] of handlers) {
        try { session.setActionHandler(action, null) } catch { /* Unsupported on this browser. */ }
      }
    }
  }, [currentOccurrenceId, mediaSessionControls, current]) // Registered for the active music occurrence.

  useEffect(() => {
    if (!mediaSessionControls || !('mediaSession' in navigator) || !current) return
    navigator.mediaSession.playbackState = playing ? 'playing' : 'paused'
    if (duration > 0 && Number.isFinite(duration)) {
      try { navigator.mediaSession.setPositionState({ duration, position: Math.min(currentTime, duration), playbackRate: 1 }) }
      catch { /* Position state is optional. */ }
    }
  }, [mediaSessionControls, current, playing, duration, currentTime])

  useEffect(() => {
    const audio = audioRef.current
    audio?.pause()
    if (audio) {
      audio.removeAttribute('src')
      audio.load()
    }
    dispatchQueue({ type: 'clear' })
    pendingStartRef.current = null
    setCurrentTime(0)
    setDuration(0)
    setError(null)
  }, [activeServer?.id])

  const playQueue = (songs: Song[], startIndex = 0) => {
    if (!songs.length) return
    onMusicStart?.()
    const selectedIndex = Math.min(Math.max(startIndex, 0), songs.length - 1)
    primeSong(songs[selectedIndex])
    dispatchQueue({
      type: 'replace',
      songs,
      index: startIndex,
      shuffleOrder: shuffleEnabled
        ? createShuffleOrder(Math.min(MAX_UPCOMING_TRACKS, songs.length - selectedIndex - 1))
        : undefined,
    })
  }

  const addToQueue = (song: Song) => { if (!queue.length) { onMusicStart?.(); primeSong(song) }; dispatchQueue({ type: 'append', song }) }
  const playQueueIndex = (index: number) => { if (queue[index]) primeSong(queue[index]); dispatchQueue({ type: 'select', index }) }
  const removeFromQueue = (index: number) => dispatchQueue({ type: 'remove', index })
  const moveInQueue = (index: number, direction: -1 | 1) => dispatchQueue({ type: 'move', index, direction })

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
  const clear = () => {
    const audio = audioRef.current
    audio?.pause()
    if (audio) {
      audio.removeAttribute('src')
      audio.load()
    }
    dispatchQueue({ type: 'clear' })
    setCurrentTime(0)
    setDuration(0)
    setError(null)
  }
  const clearUpcoming = () => dispatchQueue({ type: 'clear-upcoming' })
  const toggleRepeat = () => setRepeatEnabled((enabled) => !enabled)
  const toggleShuffle = useCallback(() => dispatchQueue({
    type: 'toggle-shuffle',
    shuffleOrder: createShuffleOrder(queue.length - queueIndex - 1 + pendingCount),
  }), [queue.length, queueIndex, pendingCount])

  const queuePlayerValue = useMemo(() => ({
    current,
    queue,
    queueOccurrenceIds,
    pendingCount,
    queueIndex,
    playing,
    repeatEnabled,
    shuffleEnabled,
    toggleRepeat,
    toggleShuffle,
    dispatch: (action: QueueAction) => {
      if (action.type === 'replace' || (action.type === 'append' && !queue.length)) onMusicStart?.()
      if (action.type === 'replace' && action.songs.length) primeSong(action.songs[Math.min(Math.max(action.index, 0), action.songs.length - 1)])
      if (action.type === 'append' && !queue.length) primeSong(action.song)
      if (action.type === 'select' && queue[action.index]) primeSong(queue[action.index])
      dispatchQueue(action)
    },
  }), [current, queue, queueOccurrenceIds, queueIndex, playing, repeatEnabled, shuffleEnabled, pendingCount, toggleShuffle, onMusicStart, primeSong])

  return (
    <QueuePlayerContext.Provider value={queuePlayerValue}>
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
          repeatEnabled,
          shuffleEnabled,
          playQueue,
          addToQueue,
          playQueueIndex,
          removeFromQueue,
          moveInQueue,
          toggle,
          next,
          previous,
          seek,
          clear,
          clearUpcoming,
          toggleRepeat,
          toggleShuffle,
        }}
      >
        {children}
      </PlayerContext.Provider>
    </QueuePlayerContext.Provider>
  )
}

export function usePlayer() {
  const context = useContext(PlayerContext)
  if (!context) throw new Error('usePlayer must be used inside PlayerProvider')
  return context
}

export function useQueuePlayer() {
  const context = useContext(QueuePlayerContext)
  if (!context) throw new Error('useQueuePlayer must be used inside PlayerProvider')
  const { dispatch, ...state } = context
  const queueFull = state.queue.length - state.queueIndex - 1 >= MAX_UPCOMING_TRACKS
  return {
    ...state,
    queueFull,
    playGenre: (songs: Song[]) => dispatch({ type: 'replace', songs, index: 0, fullGenre: true }),
    playQueue: (songs: Song[], index = 0) => {
      const selectedIndex = Math.min(Math.max(index, 0), songs.length - 1)
      dispatch({
        type: 'replace',
        songs,
        index,
        shuffleOrder: state.shuffleEnabled
          ? createShuffleOrder(Math.min(MAX_UPCOMING_TRACKS, songs.length - selectedIndex - 1))
          : undefined,
      })
    },
    addToQueue: (song: Song) => dispatch({ type: 'append', song }),
    playQueueIndex: (index: number) => dispatch({ type: 'select', index }),
    removeFromQueue: (index: number) => dispatch({ type: 'remove', index }),
    moveInQueue: (index: number, direction: -1 | 1) => dispatch({ type: 'move', index, direction }),
    clearUpcoming: () => dispatch({ type: 'clear-upcoming' }),
  }
}
