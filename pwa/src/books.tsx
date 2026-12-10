/* oxlint-disable react/only-export-components, react/set-state-in-effect */
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { BookOpen, ChevronLeft, LoaderCircle, Pause, Play, RotateCcw, RotateCw, SkipBack, SkipForward } from 'lucide-react'
import { createContext, useCallback, useContext, useEffect, useEffectEvent, useRef, useState, type ReactNode } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { Artwork } from '../../src/components/Artwork'
import { MarqueeTitle, SystemTime } from '../../src/components/PlaybackHeading'
import { formatTime } from '../../src/components/Media'
import { usePlayer } from '../../src/context/PlayerContext'
import { useServers } from '../../src/context/ServerContext'
import { artworkUrl, streamUrl, subsonic } from '../../src/lib/subsonic'
import { audiobookNavigation, chapterPosition, navigationIndex } from '../../src/lib/audiobookNavigation'
import type { AlbumDetail, AudiobookProgress, ServerProfile } from '../../src/types'

let stopBook: (() => void) | null = null
export function stopActiveBook() { stopBook?.() }

interface BookState {
  book: AlbumDetail | null
  chapterIndex: number
  playing: boolean
  loading: boolean
  position: number
  duration: number
  speed: number
  error: string | null
  start: (book: AlbumDetail, profile: ServerProfile, progress?: AudiobookProgress, chapter?: number) => void
  toggle: () => void
  seek: (seconds: number) => void
  chapter: (index: number) => void
  marker: (index: number) => void
  markerIndex: number
  restart: () => void
  setSpeed: (speed: number) => void
  stop: () => void
}

const BookContext = createContext<BookState | null>(null)
const speeds = [0.75, 1, 1.25, 1.5, 2]

export function BookProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const music = usePlayer()
  const { activeServer } = useServers()
  const [book, setBook] = useState<AlbumDetail | null>(null)
  const [chapterIndex, setChapterIndex] = useState(0)
  const [playing, setPlaying] = useState(false)
  const [loading, setLoading] = useState(false)
  const [position, setPosition] = useState(0)
  const [duration, setDuration] = useState(0)
  const [speed, setSpeedState] = useState(1)
  const [error, setError] = useState<string | null>(null)
  const audioRef = useRef<HTMLAudioElement | null>(null)
  const profileRef = useRef<ServerProfile | null>(null)
  const bookRef = useRef<AlbumDetail | null>(null)
  const indexRef = useRef(0)
  const activeFileRef = useRef<string | null>(null)
  const pendingSeek = useRef(0)
  const scrobbleClock = useRef(0)
  const mp3Fallback = useRef(false)
  const completedRef = useRef(false)
  const changingRef = useRef(false)

  const save = useCallback((completed = completedRef.current) => {
    const item = bookRef.current
    const chapter = item?.song?.[indexRef.current]
    const server = profileRef.current
    if (item && chapter && server && audioRef.current) {
      void subsonic.saveAudiobookProgress(server, item.id, chapter.id, audioRef.current.currentTime * 1000, completed)
        .then(() => queryClient.invalidateQueries({ queryKey: ['audiobooks', server.id, 'recent'] }))
        .catch(() => undefined)
    }
  }, [queryClient])

  const stop = () => {
    save()
    audioRef.current?.pause()
    audioRef.current?.removeAttribute('src')
    audioRef.current?.load()
    bookRef.current = null
    activeFileRef.current = null
    profileRef.current = null
    setBook(null)
    setPlaying(false)
    setLoading(false)
    if ('mediaSession' in navigator) {
      navigator.mediaSession.metadata = null
      navigator.mediaSession.playbackState = 'none'
    }
  }

  const onEnded = useEffectEvent(() => {
    const item = bookRef.current
    if (!item) return
    if (indexRef.current + 1 < (item.song?.length ?? 0)) {
      save()
      load(indexRef.current + 1, 0, true)
    } else {
      completedRef.current = true
      save(true)
      setPlaying(false)
      if ('mediaSession' in navigator) navigator.mediaSession.playbackState = 'paused'
    }
  })

  useEffect(() => {
    const audio = new Audio()
    audio.preload = 'auto'
    audioRef.current = audio
    const time = () => {
      setPosition(audio.currentTime)
      if (Math.floor(audio.currentTime) >= scrobbleClock.current + 5) {
        scrobbleClock.current = Math.floor(audio.currentTime)
        save()
      }
      if ('mediaSession' in navigator && Number.isFinite(audio.duration) && audio.duration > 0) {
        try { navigator.mediaSession.setPositionState({ duration: audio.duration, position: Math.min(audio.currentTime, audio.duration), playbackRate: audio.playbackRate }) }
        catch { /* Optional on WebKit. */ }
      }
    }
    const loaded = () => {
      const seek = Math.min(pendingSeek.current, Number.isFinite(audio.duration) ? audio.duration : pendingSeek.current)
      audio.currentTime = seek
      setDuration(Number.isFinite(audio.duration) ? audio.duration : (bookRef.current?.song?.[indexRef.current]?.duration ?? 0))
      changingRef.current = false
    }
    const started = () => { setPlaying(true); setLoading(false); setError(null) }
    const paused = () => { setPlaying(false); if (!changingRef.current) save() }
    const waiting = () => setLoading(true)
    const failed = () => {
      const server = profileRef.current
      const song = bookRef.current?.song?.[indexRef.current]
      if (!mp3Fallback.current && server && song) {
        mp3Fallback.current = true
        audio.src = streamUrl(server, song, 'mp3')
        void audio.play().catch(() => { setError('This chapter could not be played.'); setLoading(false) })
      } else { setError('This chapter could not be played.'); setLoading(false) }
    }
    audio.addEventListener('timeupdate', time)
    audio.addEventListener('loadedmetadata', loaded)
    audio.addEventListener('playing', started)
    audio.addEventListener('pause', paused)
    audio.addEventListener('waiting', waiting)
    audio.addEventListener('error', failed)
    audio.addEventListener('ended', onEnded)
    const leaving = () => save()
    window.addEventListener('pagehide', leaving)
    return () => {
      save()
      window.removeEventListener('pagehide', leaving)
      audio.pause()
      audio.removeAttribute('src')
      audio.load()
      audioRef.current = null
    }
  }, [save])

  useEffect(() => {
    stopBook = stop
    return () => { if (stopBook === stop) stopBook = null }
  })

  const onServerChange = useEffectEvent(() => {
    const previous = profileRef.current
    if (bookRef.current && (previous?.id !== activeServer?.id || previous?.url !== activeServer?.url
      || previous?.username !== activeServer?.username || previous?.password !== activeServer?.password)) stop()
  })
  useEffect(() => { onServerChange() }, [activeServer])

  function load(index: number, seconds: number, autoplay: boolean) {
    const next = bookRef.current?.song?.[index]
    const server = profileRef.current
    const audio = audioRef.current
    if (!next || !server || !audio) return
    if (index === indexRef.current && activeFileRef.current === next.id) {
      completedRef.current = false
      audio.currentTime = seconds
      setPosition(seconds)
      save(false)
      if (autoplay) void audio.play().catch(() => setError('This chapter could not be played.'))
      return
    }
    changingRef.current = true
    activeFileRef.current = next.id
    completedRef.current = false
    indexRef.current = index
    pendingSeek.current = Math.max(0, seconds)
    scrobbleClock.current = Math.floor(seconds)
    mp3Fallback.current = false
    setChapterIndex(index)
    setPosition(seconds)
    setDuration(next.duration ?? 0)
    setError(null)
    setLoading(autoplay)
    audio.src = streamUrl(server, next)
    audio.playbackRate = speed
    if (autoplay) void audio.play().catch(() => { setLoading(false); setError('This chapter could not be played.') })
    if ('mediaSession' in navigator && typeof MediaMetadata !== 'undefined') {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: next.title, artist: bookRef.current?.artist, album: bookRef.current?.name,
        artwork: bookRef.current?.coverArt ? [{ src: artworkUrl(server, bookRef.current.coverArt, 512) }] : [],
      })
      navigator.mediaSession.playbackState = autoplay ? 'playing' : 'paused'
    }
  }

  const start = (item: AlbumDetail, server: ServerProfile, progress?: AudiobookProgress, selected?: number) => {
    if (!item.song?.length) return
    save()
    if (bookRef.current?.id !== item.id || profileRef.current?.id !== server.id) activeFileRef.current = null
    music.clear()
    bookRef.current = item
    profileRef.current = server
    setBook(item)
    const index = selected ?? (progress?.completed ? 0 : Math.max(0, item.song.findIndex((chapter) => chapter.id === progress?.trackId)))
    load(index, selected === undefined && !progress?.completed ? (progress?.positionMs ?? 0) / 1000 : 0, true)
  }

  const toggle = () => {
    const audio = audioRef.current
    if (!audio || !bookRef.current) return
    if (audio.paused) void audio.play().catch(() => setError('This chapter could not be played.'))
    else { audio.pause(); save() }
  }
  const seek = useCallback((seconds: number) => {
    const audio = audioRef.current
    if (!audio) return
    audio.currentTime = Math.min(Math.max(0, seconds), Number.isFinite(audio.duration) ? audio.duration : seconds)
    setPosition(audio.currentTime)
    save()
  }, [save])
  const chapter = (index: number) => { save(); load(index, 0, true) }
  const marker = (index: number) => {
    const entry = bookRef.current && audiobookNavigation(bookRef.current)[index]
    if (!entry) return
    const fileIndex = bookRef.current?.song?.findIndex((song) => song.id === entry.track.id) ?? -1
    save()
    load(fileIndex, entry.startMs / 1000, true)
  }
  const markerIndex = navigationIndex(book ? audiobookNavigation(book) : [], book?.song?.[chapterIndex]?.id, position * 1000)
  const restart = () => {
    const entries = bookRef.current ? audiobookNavigation(bookRef.current) : []
    const active = entries[navigationIndex(entries, bookRef.current?.song?.[indexRef.current]?.id, audioRef.current?.currentTime ? audioRef.current.currentTime * 1000 : 0)]
    const first = active?.bookTitle ? entries.findIndex((entry) => entry.bookTitle === active.bookTitle) : -1
    if (first >= 0) marker(first)
    else { save(); load(0, 0, true) }
  }
  const changeSpeed = (rate: number) => { setSpeedState(rate); if (audioRef.current) audioRef.current.playbackRate = rate }

  const remoteChapter = useEffectEvent((index: number) => marker(index))

  useEffect(() => {
    if (!book || !('mediaSession' in navigator)) return
    const session = navigator.mediaSession
    const actions: Array<[MediaSessionAction, MediaSessionActionHandler]> = [
      ['play', () => { if (audioRef.current?.paused) void audioRef.current.play().catch(() => undefined) }],
      ['pause', () => audioRef.current?.pause()],
      ['previoustrack', () => remoteChapter(Math.max(0, navigationIndex(bookRef.current ? audiobookNavigation(bookRef.current) : [], bookRef.current?.song?.[indexRef.current]?.id, audioRef.current?.currentTime ? audioRef.current.currentTime * 1000 : 0) - 1))],
      ['nexttrack', () => remoteChapter(Math.min((bookRef.current ? audiobookNavigation(bookRef.current).length : 1) - 1, navigationIndex(bookRef.current ? audiobookNavigation(bookRef.current) : [], bookRef.current?.song?.[indexRef.current]?.id, audioRef.current?.currentTime ? audioRef.current.currentTime * 1000 : 0) + 1))],
      ['seekto', (details) => { if (details.seekTime !== undefined) seek(details.seekTime) }],
      ['seekbackward', (details) => seek((audioRef.current?.currentTime ?? 0) - (details.seekOffset ?? 10))],
      ['seekforward', (details) => seek((audioRef.current?.currentTime ?? 0) + (details.seekOffset ?? 30))],
    ]
    for (const [action, handler] of actions) {
      try { session.setActionHandler(action, handler) } catch { /* Not supported on this browser. */ }
    }
    return () => {
      for (const [action] of actions) {
        try { session.setActionHandler(action, null) } catch { /* Not supported on this browser. */ }
      }
    }
  }, [book, seek])

  return <BookContext.Provider value={{ book, chapterIndex, markerIndex, playing, loading, position, duration, speed, error, start, toggle, seek, chapter, marker, restart, setSpeed: changeSpeed, stop }}>{children}</BookContext.Provider>
}

export function useBook() {
  const context = useContext(BookContext)
  if (!context) throw new Error('useBook must be used inside BookProvider')
  return context
}

export function BookDetail() {
  const { bookId = '' } = useParams()
  const navigate = useNavigate()
  const server = useServers().activeServer!
  const playback = useBook()
  const book = useQuery({ queryKey: ['pwa-book', server.id, bookId], queryFn: ({ signal }) => subsonic.getAudiobook(server, bookId, signal) })
  const progress = useQuery({ queryKey: ['pwa-book-progress', server.id, bookId], queryFn: ({ signal }) => subsonic.getAudiobookProgress(server, bookId, signal), retry: 0 })

  if (book.error) return <div className="page error-panel">Could not load this audiobook. <button type="button" onClick={() => void book.refetch()}>Retry</button></div>
  if (!book.data) return <div className="page loading-copy">Opening this audiobook...</div>
  const item = book.data
  const markers = audiobookNavigation(item)
  const active = playback.book?.id === item.id
  const chapterProgress = chapterPosition(markers[playback.markerIndex], playback.position * 1000, playback.duration * 1000)
  return <div className="page detail-page audiobook-detail">
    <SystemTime className="audiobook-clock" />
    <button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button>
    <header className="album-hero audiobook-hero">
      <Artwork coverArt={item.coverArt ?? item.id} alt={`${item.name} cover`} size={512} />
      <div><p className="eyebrow">Audiobook</p><MarqueeTitle title={item.name} />
        {item.artistId ? <Link className="artist-link" to={`/audiobooks/authors/${item.artistId}`}>{item.artist}</Link> : <p>{item.artist}</p>}
        <p className="album-meta">{markers.length} chapters · {formatTime(item.duration ?? 0)}</p>
      </div>
    </header>
    {active ? <section className="pwa-book-controls" aria-label="Audiobook player">
      <h2>{markers[playback.markerIndex]?.bookTitle ? `${markers[playback.markerIndex].bookTitle} · ` : ''}{markers[playback.markerIndex]?.title}</h2>
      <input aria-label="Chapter position" type="range" min="0" max={chapterProgress.durationMs / 1000} step="any" disabled={chapterProgress.durationMs <= 0} value={chapterProgress.positionMs / 1000} onChange={(event) => playback.seek((chapterProgress.startMs + Math.min(chapterProgress.durationMs, Math.max(0, Number(event.target.value) * 1000))) / 1000)} />
      <div className="pwa-times"><span>{formatTime(chapterProgress.positionMs / 1000)}</span><span>{formatTime(chapterProgress.durationMs / 1000)}</span></div>
      <div className="pwa-book-transport">
        <button aria-label="Previous chapter" type="button" onClick={() => playback.marker(Math.max(0, playback.markerIndex - 1))}><SkipBack /></button>
        <button aria-label="Back 10 seconds" type="button" onClick={() => playback.seek(playback.position - 10)}><RotateCcw /></button>
        <button className="pwa-primary-play" aria-label={playback.playing ? 'Pause' : 'Play'} type="button" onClick={playback.toggle}>
          {playback.loading ? <LoaderCircle className="spin" /> : playback.playing ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}
        </button>
        <button aria-label="Forward 30 seconds" type="button" onClick={() => playback.seek(playback.position + 30)}><RotateCw /></button>
        <button aria-label="Next chapter" type="button" onClick={() => playback.marker(Math.min(markers.length - 1, playback.markerIndex + 1))}><SkipForward /></button>
      </div>
      <div className="pwa-book-options"><button type="button" onClick={playback.restart}>Restart book</button><label>Speed <select value={playback.speed} onChange={(event) => playback.setSpeed(Number(event.target.value))}>{speeds.map((speed) => <option value={speed} key={speed}>{speed}×</option>)}</select></label></div>
      {playback.error && <p role="alert" className="player-error">{playback.error}</p>}
    </section> : <button className="button" type="button" disabled={!item.song?.length || progress.isPending && !progress.error} onClick={() => playback.start(item, server, progress.data)}><Play /> {progress.isPending && !progress.error ? 'Loading progress...' : progress.data?.completed ? 'Restart book' : 'Resume book'}</button>}
    <h2>Chapters</h2>
    <ol className="chapter-list">{markers.map((chapter, index) => <li key={`${chapter.track.id}-${chapter.id}`} className={active && playback.markerIndex === index ? 'is-playing' : ''}>
      {chapter.bookTitle && (index === 0 || markers[index - 1].bookTitle !== chapter.bookTitle) && <button type="button" onClick={() => active ? playback.marker(index) : playback.start(item, server, { albumId: item.id, trackId: chapter.track.id, positionMs: chapter.startMs, completed: false })}><strong>{chapter.bookTitle}</strong></button>}
      <button type="button" aria-current={active && playback.markerIndex === index ? 'true' : undefined} onClick={() => active ? playback.marker(index) : playback.start(item, server, { albumId: item.id, trackId: chapter.track.id, positionMs: chapter.startMs, completed: false })}><span className="song-number">{index + 1}</span><span className="song-copy"><strong>{chapter.title}</strong><span>{formatTime((chapter.endMs - chapter.startMs) / 1000)}</span></span></button>
    </li>)}</ol>
    {!item.song?.length && <p><BookOpen /> No playable chapters found.</p>}
  </div>
}
