/* oxlint-disable react/set-state-in-effect, react-hooks/exhaustive-deps */
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ChevronLeft, LoaderCircle, Pause, Play, RotateCcw, RotateCw, SkipBack, SkipForward } from 'lucide-react'
import { useEffect, useEffectEvent, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { Artwork } from '../components/Artwork'
import { MarqueeTitle, SystemTime } from '../components/PlaybackHeading'
import { formatTime } from '../components/Media'
import { usePlayer } from '../context/PlayerContext'
import { useServers } from '../context/ServerContext'
import { streamUrl, subsonic } from '../lib/subsonic'
import { audiobookNavigation, chapterPosition, navigationIndex } from '../lib/audiobookNavigation'
import type { AlbumDetail, AudiobookProgress } from '../types'
import { ErrorPanel } from './Home'

const SPEEDS = [0.75, 1, 1.25, 1.5, 2]

export function AudiobookPage() {
  const { bookId = '' } = useParams()
  const { activeServer: server } = useServers()
  const book = useQuery({ queryKey: ['audiobook', server!.id, bookId], queryFn: ({ signal }) => subsonic.getAudiobook(server!, bookId, signal) })
  const progress = useQuery({ queryKey: ['audiobook-progress', server!.id, bookId], queryFn: ({ signal }) => subsonic.getAudiobookProgress(server!, bookId, signal) })

  if (book.error || progress.error) return <div className="page"><ErrorPanel error={book.error ?? progress.error} retry={() => { void book.refetch(); void progress.refetch() }} /></div>
  if (!book.data || !progress.data) return <div className="loading-copy page">Taking this audiobook off the shelf...</div>
  return <AudiobookPlayer key={book.data.id} book={book.data} saved={progress.data} />
}

function AudiobookPlayer({ book, saved }: { book: AlbumDetail; saved: AudiobookProgress }) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const { activeServer: server } = useServers()
  const music = usePlayer()
  const chapters = book.song ?? []
  const markers = audiobookNavigation(book)
  const savedIndex = Math.max(0, chapters.findIndex((chapter) => chapter.id === saved.trackId))
  const initialChapterIndex = saved.completed ? 0 : savedIndex
  const [chapterIndex, setChapterIndex] = useState(initialChapterIndex)
  const [currentTime, setCurrentTime] = useState(saved.completed ? 0 : saved.positionMs / 1000)
  const [duration, setDuration] = useState(chapters[initialChapterIndex]?.duration ?? 0)
  const [playing, setPlaying] = useState(false)
  const [loading, setLoading] = useState(false)
  const [speed, setSpeed] = useState(1)
  const [error, setError] = useState<string | null>(null)
  const audioRef = useRef<HTMLAudioElement | null>(null)
  const pendingSeekRef = useRef(saved.completed ? 0 : saved.positionMs / 1000)
  const shouldPlayRef = useRef(false)
  const transitioningRef = useRef(false)
  const chapterIndexRef = useRef(chapterIndex)
  const chapter = chapters[chapterIndex]
  const activeMarker = navigationIndex(markers, chapter?.id, currentTime * 1000)
  const chapterProgress = chapterPosition(markers[activeMarker], currentTime * 1000, duration * 1000)

  const jumpToMarker = (markerIndex: number) => {
    const marker = markers[markerIndex]
    if (!marker) return
    const fileIndex = chapters.findIndex((track) => track.id === marker.track.id)
    selectChapter(fileIndex, marker.startMs / 1000, true)
  }

  const saveProgress = (completed = false) => {
    const audio = audioRef.current
    const activeChapter = chapters[chapterIndexRef.current]
    if (!server || !activeChapter || !audio) return
    void subsonic.saveAudiobookProgress(server, book.id, activeChapter.id, audio.currentTime * 1000, completed)
      .then(() => queryClient.invalidateQueries({ queryKey: ['audiobooks', server.id, 'recent'] }))
      .catch(() => undefined)
  }

  const selectChapter = (index: number, seek = 0, autoplay = shouldPlayRef.current) => {
    if (!chapters[index]) return
    saveProgress(false)
    if (autoplay) music.clear()
    const audio = audioRef.current
    if (index === chapterIndexRef.current && audio) {
      pendingSeekRef.current = seek
      shouldPlayRef.current = autoplay
      audio.currentTime = seek
      setCurrentTime(seek)
      saveProgress(false)
      if (autoplay) {
        setLoading(true)
        void audio.play().catch(() => { shouldPlayRef.current = false; setError('This chapter could not be played.'); setLoading(false) })
      }
      return
    }
    transitioningRef.current = true
    pendingSeekRef.current = seek
    shouldPlayRef.current = autoplay
    chapterIndexRef.current = index
    setChapterIndex(index)
  }

  const onEnded = useEffectEvent(() => {
    if (chapterIndex < chapters.length - 1) {
      selectChapter(chapterIndex + 1, 0, true)
    } else {
      shouldPlayRef.current = false
      setPlaying(false)
      saveProgress(true)
    }
  })

  useEffect(() => {
    const audio = new Audio()
    audio.preload = 'metadata'
    audio.playbackRate = speed
    audioRef.current = audio
    const onTime = () => setCurrentTime(audio.currentTime)
    const onDuration = () => setDuration(Number.isFinite(audio.duration) ? audio.duration : (chapters[chapterIndex]?.duration ?? 0))
    const onLoaded = () => {
      transitioningRef.current = false
      audio.currentTime = Math.min(pendingSeekRef.current, Number.isFinite(audio.duration) ? audio.duration : pendingSeekRef.current)
      setCurrentTime(audio.currentTime)
      setLoading(shouldPlayRef.current)
      if (shouldPlayRef.current) void audio.play().catch(() => { shouldPlayRef.current = false; setError('This chapter could not be played.'); setLoading(false) })
    }
    const onPlaying = () => { setPlaying(true); setLoading(false); setError(null) }
    const onPause = () => { setPlaying(false); if (!transitioningRef.current) saveProgress(false) }
    const onWaiting = () => setLoading(true)
    const onError = () => { shouldPlayRef.current = false; setError('This chapter could not be played.'); setLoading(false); setPlaying(false) }
    const ended = () => onEnded()
    audio.addEventListener('timeupdate', onTime)
    audio.addEventListener('durationchange', onDuration)
    audio.addEventListener('loadedmetadata', onLoaded)
    audio.addEventListener('playing', onPlaying)
    audio.addEventListener('pause', onPause)
    audio.addEventListener('waiting', onWaiting)
    audio.addEventListener('error', onError)
    audio.addEventListener('ended', ended)
    return () => {
      saveProgress(false)
      audio.removeEventListener('timeupdate', onTime)
      audio.removeEventListener('durationchange', onDuration)
      audio.removeEventListener('loadedmetadata', onLoaded)
      audio.removeEventListener('playing', onPlaying)
      audio.removeEventListener('pause', onPause)
      audio.removeEventListener('waiting', onWaiting)
      audio.removeEventListener('error', onError)
      audio.removeEventListener('ended', ended)
      audio.pause()
      audio.removeAttribute('src')
      audio.load()
    }
  }, [])

  useEffect(() => {
    const audio = audioRef.current
    if (!audio || !server || !chapter) return
    setCurrentTime(pendingSeekRef.current)
    setDuration(chapter.duration ?? 0)
    setError(null)
    audio.src = streamUrl(server, chapter)
    audio.load()
  }, [chapter, server])

  useEffect(() => {
    const interval = window.setInterval(() => {
      if (shouldPlayRef.current) saveProgress(false)
    }, 5_000)
    return () => window.clearInterval(interval)
  }, [])

  const toggle = () => {
    const audio = audioRef.current
    if (!audio || !chapter) return
    if (audio.paused) {
      music.clear()
      shouldPlayRef.current = true
      setLoading(true)
      void audio.play().catch(() => { shouldPlayRef.current = false; setError('This chapter could not be played.'); setLoading(false) })
    } else {
      shouldPlayRef.current = false
      audio.pause()
    }
  }
  const seek = (seconds: number) => {
    const audio = audioRef.current
    if (!audio) return
    audio.currentTime = Math.min(Math.max(0, seconds), duration || seconds)
    setCurrentTime(audio.currentTime)
    saveProgress(false)
  }
  const restart = () => selectChapter(0, 0, true)
  const changeSpeed = (value: number) => {
    setSpeed(value)
    if (audioRef.current) audioRef.current.playbackRate = value
  }

  if (!chapter) return <div className="page empty-state"><h1>No chapters found</h1><p>This audiobook does not have any playable chapters.</p></div>
  return (
    <div className="page detail-page audiobook-detail">
      <SystemTime className="audiobook-clock" />
      <header className="album-hero audiobook-hero">
        <div className="album-art-column"><button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button><Artwork coverArt={book.coverArt ?? book.id} alt={`${book.name} cover`} size={512} /></div>
        <div><p className="eyebrow">Audiobook</p><MarqueeTitle title={book.name} />{book.artistId ? <Link className="artist-link" to={`/audiobooks/authors/${book.artistId}`}>{book.artist}</Link> : <p>{book.artist ?? 'Unknown author'}</p>}<p className="album-meta">{[book.year, book.genre, `${markers.length} chapters`, formatTime(book.duration ?? 0)].filter(Boolean).join(' · ')}</p></div>
      </header>

      <section className="audiobook-player" aria-label="Audiobook player">
        <div className="audiobook-now"><p className="eyebrow">Chapter {activeMarker + 1} of {markers.length}</p><h2>{markers[activeMarker]?.bookTitle ? `${markers[activeMarker].bookTitle} · ` : ''}{markers[activeMarker]?.title ?? chapter.title}</h2></div>
        <label className="seek-control"><span className="sr-only">Chapter position</span><input aria-label="Chapter position" type="range" min="0" max={chapterProgress.durationMs / 1000} step="any" disabled={chapterProgress.durationMs <= 0} value={chapterProgress.positionMs / 1000} onChange={(event) => seek((chapterProgress.startMs + Math.min(chapterProgress.durationMs, Math.max(0, Number(event.target.value) * 1000))) / 1000)} /><div><span>{formatTime(chapterProgress.positionMs / 1000)}</span><span>{formatTime(chapterProgress.durationMs / 1000)}</span></div></label>
        <div className="transport audiobook-transport">
          <button className="icon-button" type="button" onClick={() => jumpToMarker(activeMarker - 1)} disabled={activeMarker === 0} aria-label="Previous chapter"><SkipBack fill="currentColor" /></button>
          <button className="icon-button skip-time" type="button" onClick={() => seek(currentTime - 10)} aria-label="Back 10 seconds"><RotateCcw /><small>10</small></button>
          <button className="player-button player-button--large" type="button" onClick={toggle} aria-label={playing ? 'Pause' : 'Play'}>{loading ? <LoaderCircle className="spin" /> : playing ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button>
          <button className="icon-button skip-time" type="button" onClick={() => seek(currentTime + 30)} aria-label="Forward 30 seconds"><RotateCw /><small>30</small></button>
          <button className="icon-button" type="button" onClick={() => jumpToMarker(activeMarker + 1)} disabled={activeMarker >= markers.length - 1} aria-label="Next chapter"><SkipForward fill="currentColor" /></button>
        </div>
        <div className="audiobook-options"><button className="text-button" type="button" onClick={() => { const first = markers.findIndex((marker) => marker.bookTitle && marker.bookTitle === markers[activeMarker]?.bookTitle); if (first >= 0) jumpToMarker(first); else restart() }}><RotateCcw /> Restart book</button><label>Speed <select value={speed} onChange={(event) => changeSpeed(Number(event.target.value))}>{SPEEDS.map((value) => <option value={value} key={value}>{value}x</option>)}</select></label></div>
        {error && <p className="player-error" role="alert">{error}</p>}
      </section>

      <section className="artist-section"><h2>Chapters</h2><ol className="chapter-list">{markers.map((item, index) => <li className={index === activeMarker ? 'is-playing' : ''} key={`${item.track.id}-${item.id}`}>
        {item.bookTitle && (index === 0 || markers[index - 1].bookTitle !== item.bookTitle) && <button type="button" onClick={() => jumpToMarker(index)}><strong>{item.bookTitle}</strong></button>}
        <button type="button" aria-current={index === activeMarker ? 'true' : undefined} onClick={() => jumpToMarker(index)}><span className="song-number">{index + 1}</span><span className="song-copy"><strong>{item.title}</strong><span>{formatTime((item.endMs - item.startMs) / 1000)}</span></span></button></li>)}</ol></section>
    </div>
  )
}
