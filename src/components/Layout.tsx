import {
  ChevronDown,
  Home,
  Library,
  LoaderCircle,
  Pause,
  Play,
  Search,
  Settings,
  SkipBack,
  SkipForward,
  Tags,
} from 'lucide-react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import { usePlayer } from '../context/PlayerContext'
import { useServers } from '../context/ServerContext'
import { Artwork } from './Artwork'

export function Layout() {
  const { profiles, activeServer, selectProfile } = useServers()
  const queryClient = useQueryClient()
  const location = useLocation()

  const switchServer = (id: string) => {
    selectProfile(id)
    void queryClient.cancelQueries()
    queryClient.clear()
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <NavLink className="brand" to="/" aria-label="Music home">
          <span className="brand-mark">M</span>
          <span>Music</span>
        </NavLink>
        <label className="server-picker">
          <span className="sr-only">Active server</span>
          <select value={activeServer?.id ?? ''} onChange={(event) => switchServer(event.target.value)}>
            {profiles.map((profile) => (
              <option value={profile.id} key={profile.id}>
                {profile.name}
              </option>
            ))}
          </select>
          <ChevronDown aria-hidden="true" />
        </label>
        <nav className="top-actions" aria-label="Primary navigation">
          <NavLink className="nav-button" to="/search" aria-label="Search">
            <Search /> <span>Search</span>
          </NavLink>
          <NavLink className="icon-button" to="/settings" aria-label="Settings">
            <Settings />
          </NavLink>
        </nav>
      </header>

      <aside className="side-nav" aria-label="Library navigation">
        <NavLink to="/"><Home /> Home</NavLink>
        <NavLink to="/artists"><Library /> Artists</NavLink>
        <NavLink to="/albums"><span className="album-nav-icon">▣</span> Albums</NavLink>
        <NavLink to="/genres"><Tags /> Genres</NavLink>
      </aside>

      <main className="content"><Outlet /></main>
      {location.pathname !== '/now-playing' && <MiniPlayer />}
    </div>
  )
}

function MiniPlayer() {
  const navigate = useNavigate()
  const { current, playing, loading, currentTime, duration, toggle, next, previous, queueIndex, queue } = usePlayer()
  if (!current) return null
  const progress = duration > 0 ? Math.min(1, Math.max(0, currentTime / duration)) : 0

  return (
    <section className="mini-player" aria-label="Current track">
      <button className="mini-track" type="button" onClick={() => navigate('/now-playing')}>
        <Artwork coverArt={current.coverArt ?? current.albumId} alt="" size={128} />
        <span>
          <strong>{current.title}</strong>
          <small>{current.artist ?? 'Unknown artist'}</small>
        </span>
      </button>
      <div className="mini-controls">
        <button className="icon-button" type="button" onClick={previous} disabled={queueIndex === 0 && currentTime < 5} aria-label="Previous track">
          <SkipBack fill="currentColor" />
        </button>
        <button className="player-button" type="button" onClick={toggle} aria-label={playing ? 'Pause' : 'Play'}>
          {loading ? <LoaderCircle className="spin" /> : playing ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}
        </button>
        <button className="icon-button" type="button" onClick={next} disabled={queueIndex >= queue.length - 1} aria-label="Next track">
          <SkipForward fill="currentColor" />
        </button>
      </div>
      <span
        className="mini-progress"
        style={{ transform: `scaleX(${progress})` }}
        aria-hidden="true"
      />
    </section>
  )
}
