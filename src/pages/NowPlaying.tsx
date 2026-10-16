import { useQuery } from '@tanstack/react-query'
import { useEffect, useRef, useState, type CSSProperties, type PointerEvent as ReactPointerEvent } from 'react'
import { ChevronLeft, ChevronRight, ListMusic, LoaderCircle, Pause, Play, Repeat, Shuffle, SkipBack, SkipForward } from 'lucide-react'
import { Link, useNavigate } from 'react-router-dom'
import { Artwork } from '../components/Artwork'
import { formatTime } from '../components/Media'
import { QueuePanel } from '../components/QueuePanel'
import { Visualization } from '../components/Visualization'
import { usePlayer } from '../context/PlayerContext'
import { useServers } from '../context/ServerContext'
import { formatReleaseDate } from '../lib/format'
import { isDownwardSwipe } from '../lib/gesture'
import { useMediaQuery } from '../lib/media'
import { subsonic } from '../lib/subsonic'

const systemTimeFormatter = new Intl.DateTimeFormat(undefined, {
  hour: 'numeric',
  minute: '2-digit',
})

function SystemTime() {
  const [now, setNow] = useState(() => new Date())

  useEffect(() => {
    let interval = 0
    const timeout = window.setTimeout(() => {
      setNow(new Date())
      interval = window.setInterval(() => setNow(new Date()), 60_000)
    }, 60_000 - Date.now() % 60_000)

    return () => {
      window.clearTimeout(timeout)
      window.clearInterval(interval)
    }
  }, [])

  return <time className="now-clock" dateTime={now.toISOString()}>{systemTimeFormatter.format(now)}</time>
}

function MarqueeTitle({ title }: { title: string }) {
  const viewportRef = useRef<HTMLHeadingElement>(null)
  const titleRef = useRef<HTMLSpanElement>(null)
  const [overflowing, setOverflowing] = useState(false)
  const [duration, setDuration] = useState(12)

  useEffect(() => {
    const measure = () => {
      const viewport = viewportRef.current
      const text = titleRef.current
      if (!viewport || !text) return
      setOverflowing(text.scrollWidth > viewport.clientWidth)
      setDuration(Math.max(12, text.scrollWidth / 35))
    }

    measure()
    if (typeof ResizeObserver === 'undefined') {
      window.addEventListener('resize', measure)
      return () => window.removeEventListener('resize', measure)
    }
    const observer = new ResizeObserver(measure)
    observer.observe(viewportRef.current!)
    observer.observe(titleRef.current!)
    return () => observer.disconnect()
  }, [title])

  return (
    <h1 ref={viewportRef} className={overflowing ? 'now-title is-overflowing' : 'now-title'}>
      <span className="now-title-track" style={{ '--marquee-duration': `${duration}s` } as CSSProperties}>
        <span ref={titleRef}>{title}</span>
        {overflowing && <span aria-hidden="true">{title}</span>}
      </span>
    </h1>
  )
}

export function NowPlayingPage() {
  const navigate = useNavigate()
  const swipeStart = useRef<{ x: number; y: number; pointerId: number } | null>(null)
  const queueButtonRef = useRef<HTMLButtonElement>(null)
  const [dragOffset, setDragOffset] = useState(0)
  const [dragging, setDragging] = useState(false)
  const [queueOpen, setQueueOpen] = useState(false)
  const [visualizationOpen, setVisualizationOpen] = useState(false)
  const visualizationButtonRef = useRef<HTMLButtonElement>(null)
  const suppressVisualizationClick = useRef(false)
  const compactQueue = useMediaQuery('(max-width: 1100px)')
  const { activeServer } = useServers()
  const { current, queue, queueIndex, playing, loading, currentTime, duration, error, repeatEnabled, shuffleEnabled, toggle, next, previous, seek, toggleRepeat, toggleShuffle } = usePlayer()
  const album = useQuery({
    queryKey: ['album', activeServer!.id, current?.albumId],
    queryFn: ({ signal }) => subsonic.album(activeServer!, current!.albumId!, signal),
    enabled: Boolean(current?.albumId),
  })
  const closeQueue = () => {
    setQueueOpen(false)
    requestAnimationFrame(() => queueButtonRef.current?.focus())
  }

  useEffect(() => {
    if (!queueOpen) return
    const closeForKey = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      setQueueOpen(false)
      requestAnimationFrame(() => queueButtonRef.current?.focus())
    }
    document.addEventListener('keydown', closeForKey)
    return () => document.removeEventListener('keydown', closeForKey)
  }, [queueOpen])

  if (!current) return <div className="page empty-state"><ListMusic /><h1>Nothing playing yet</h1><p>Pick a song from an album or search result.</p><Link className="button" to="/">Browse music</Link></div>

  const releaseDate = formatReleaseDate(album.data?.releaseDate, album.data?.year ?? current.year)

  const startSwipe = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (event.pointerType === 'mouse') return
    if ((event.target as HTMLElement).closest('.now-back')) return
    swipeStart.current = { x: event.clientX, y: event.clientY, pointerId: event.pointerId }
    event.currentTarget.setPointerCapture(event.pointerId)
    setDragOffset(0)
    setDragging(true)
  }

  const moveSwipe = (event: ReactPointerEvent<HTMLDivElement>) => {
    const start = swipeStart.current
    if (!start || start.pointerId !== event.pointerId) return
    setDragOffset(Math.min(120, Math.max(0, event.clientY - start.y)))
  }

  const resetSwipe = () => {
    swipeStart.current = null
    setDragOffset(0)
    setDragging(false)
  }

  const finishSwipe = (event: ReactPointerEvent<HTMLDivElement>) => {
    const start = swipeStart.current
    if (!start || start.pointerId !== event.pointerId) return resetSwipe()
    if (event.currentTarget.hasPointerCapture(event.pointerId)) {
      event.currentTarget.releasePointerCapture(event.pointerId)
    }
    const dismiss = isDownwardSwipe(start, { x: event.clientX, y: event.clientY })
    resetSwipe()
    if (dismiss) {
      suppressVisualizationClick.current = true
      navigate(-1)
    }
  }

  const openVisualization = () => {
    if (suppressVisualizationClick.current) {
      suppressVisualizationClick.current = false
      return
    }
    setVisualizationOpen(true)
  }

  const closeVisualization = () => {
    setVisualizationOpen(false)
    requestAnimationFrame(() => visualizationButtonRef.current?.focus())
  }

  return (
    <div className="now-playing-page">
      <div
        className={`now-art-shell ${dragging ? 'is-dragging' : ''}`}
        style={{ transform: `translateY(${dragOffset}px)` }}
        onPointerDown={startSwipe}
        onPointerMove={moveSwipe}
        onPointerUp={finishSwipe}
        onPointerCancel={resetSwipe}
      >
        <button className="now-back icon-button" type="button" onClick={() => navigate(-1)} aria-label="Back"><ChevronLeft /></button>
        <button ref={visualizationButtonRef} className="now-art" type="button" onClick={openVisualization} aria-label={`Open fullscreen visualization for ${current.album ?? current.title}`}>
          <span className="art-glow" aria-hidden="true" />
          <Artwork coverArt={current.coverArt ?? current.albumId} alt="" size={700} />
        </button>
      </div>
      <section className="now-controls">
        <SystemTime />
        <p className="eyebrow">Now playing</p>
        <MarqueeTitle title={current.title} />
        <p className="now-byline">{current.artistId ? <Link to={`/artists/${current.artistId}`}>{current.artist}</Link> : current.artist}<span> from </span>{current.albumId ? <Link to={`/albums/${current.albumId}`}>{current.album}</Link> : current.album}{releaseDate && <span className="release-date"> ({releaseDate})</span>}</p>
        <div className="seek-control"><input type="range" min="0" max={duration || 1} value={Math.min(currentTime, duration || 1)} onChange={(event) => seek(Number(event.target.value))} aria-label="Track position" /><div><span>{formatTime(currentTime)}</span><span>-{formatTime(Math.max(0, duration - currentTime))}</span></div></div>
        <div className="transport"><button className="mode-button icon-button" type="button" onClick={toggleRepeat} aria-label={repeatEnabled ? 'Disable repeat' : 'Enable repeat'} aria-pressed={repeatEnabled}><Repeat /></button><button className="icon-button" type="button" onClick={previous} disabled={queueIndex === 0 && currentTime < 5} aria-label="Previous track"><SkipBack fill="currentColor" /></button><button className="player-button player-button--large" type="button" onClick={toggle} aria-label={playing ? 'Pause' : 'Play'}>{loading ? <LoaderCircle className="spin" /> : playing ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button><button className="icon-button" type="button" onClick={next} disabled={queueIndex >= queue.length - 1} aria-label="Next track"><SkipForward fill="currentColor" /></button><button className="mode-button icon-button" type="button" onClick={toggleShuffle} aria-label={shuffleEnabled ? 'Disable shuffle' : 'Enable shuffle'} aria-pressed={shuffleEnabled}><Shuffle /></button></div>
        {error && <p className="player-error">{error}</p>}
      </section>
      <button
        ref={queueButtonRef}
        className="queue-open icon-button"
        type="button"
        aria-label="Open queue"
        aria-expanded={queueOpen}
        onClick={() => setQueueOpen(true)}
      >
        <ChevronRight />
      </button>
      {queueOpen && <button className="queue-backdrop" type="button" onClick={closeQueue} aria-label="Close queue" />}
      {(!compactQueue || queueOpen) && <QueuePanel open={queueOpen} onClose={closeQueue} />}
      {visualizationOpen && <Visualization coverArt={current.coverArt ?? current.albumId} alt={`${current.album ?? current.title} cover`} onClose={closeVisualization} />}
    </div>
  )
}
