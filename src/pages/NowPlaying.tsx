import { useQuery } from '@tanstack/react-query'
import { useRef, useState, type PointerEvent as ReactPointerEvent } from 'react'
import { ChevronLeft, ListMusic, LoaderCircle, Pause, Play, SkipBack, SkipForward } from 'lucide-react'
import { Link, useNavigate } from 'react-router-dom'
import { Artwork } from '../components/Artwork'
import { formatTime } from '../components/Media'
import { usePlayer } from '../context/PlayerContext'
import { useServers } from '../context/ServerContext'
import { formatReleaseDate } from '../lib/format'
import { isDownwardSwipe } from '../lib/gesture'
import { subsonic } from '../lib/subsonic'

export function NowPlayingPage() {
  const navigate = useNavigate()
  const swipeStart = useRef<{ x: number; y: number; pointerId: number } | null>(null)
  const [dragOffset, setDragOffset] = useState(0)
  const [dragging, setDragging] = useState(false)
  const { activeServer } = useServers()
  const { current, queue, queueIndex, playing, loading, currentTime, duration, error, toggle, next, previous, seek, playQueue } = usePlayer()
  const album = useQuery({
    queryKey: ['album', activeServer!.id, current?.albumId],
    queryFn: () => subsonic.album(activeServer!, current!.albumId!),
    enabled: Boolean(current?.albumId),
  })
  if (!current) return <div className="page empty-state"><ListMusic /><h1>Nothing playing yet</h1><p>Pick a song from an album or search result.</p><Link className="button" to="/">Browse music</Link></div>

  const releaseDate = formatReleaseDate(album.data?.releaseDate, album.data?.year ?? current.year)

  const startSwipe = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (event.pointerType === 'mouse') return
    if ((event.target as HTMLElement).closest('button')) return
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
    if (dismiss) navigate(-1)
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
        <div className="now-art"><div className="art-glow" aria-hidden="true" /><Artwork coverArt={current.coverArt ?? current.albumId} alt={`${current.album ?? current.title} cover`} size={700} /></div>
      </div>
      <section className="now-controls">
        <p className="eyebrow">Now playing</p>
        <h1>{current.title}</h1>
        <p className="now-byline">{current.artistId ? <Link to={`/artists/${current.artistId}`}>{current.artist}</Link> : current.artist}<span> from </span>{current.albumId ? <Link to={`/albums/${current.albumId}`}>{current.album}</Link> : current.album}{releaseDate && <span className="release-date"> ({releaseDate})</span>}</p>
        <div className="seek-control"><input type="range" min="0" max={duration || 1} value={Math.min(currentTime, duration || 1)} onChange={(event) => seek(Number(event.target.value))} aria-label="Track position" /><div><span>{formatTime(currentTime)}</span><span>-{formatTime(Math.max(0, duration - currentTime))}</span></div></div>
        <div className="transport"><button className="icon-button" type="button" onClick={previous} disabled={queueIndex === 0 && currentTime < 5} aria-label="Previous track"><SkipBack fill="currentColor" /></button><button className="player-button player-button--large" type="button" onClick={toggle} aria-label={playing ? 'Pause' : 'Play'}>{loading ? <LoaderCircle className="spin" /> : playing ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button><button className="icon-button" type="button" onClick={next} disabled={queueIndex >= queue.length - 1} aria-label="Next track"><SkipForward fill="currentColor" /></button></div>
        {error && <p className="player-error">{error}</p>}
      </section>
      <aside className="queue-panel"><div><p className="eyebrow">Up next</p><span>{queue.length} tracks</span></div><ol>{queue.map((song, index) => <li className={index === queueIndex ? 'active' : ''} key={`${song.id}-${index}`}><button type="button" onClick={() => playQueue(queue, index)}><span>{index + 1}</span><span><strong>{song.title}</strong><small>{song.artist}</small></span></button></li>)}</ol></aside>
    </div>
  )
}
