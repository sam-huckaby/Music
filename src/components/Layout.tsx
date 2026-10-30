import {
  ChevronDown,
  Home,
  BookOpen,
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
import { useState } from 'react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { usePlayer } from '../context/PlayerContext'
import { Artwork } from './Artwork'

export function Layout() {
  const location = useLocation()
  const navigate = useNavigate()
  const [libraryMenuOpen, setLibraryMenuOpen] = useState(false)
  const audiobookMode = location.pathname === '/audiobooks' || location.pathname.startsWith('/audiobooks/')
  const library = audiobookMode ? 'audiobooks' : 'music'

  const selectLibrary = (value: 'music' | 'audiobooks') => {
    setLibraryMenuOpen(false)
    navigate(value === 'audiobooks' ? '/audiobooks' : '/')
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <NavLink className="brand" to={audiobookMode ? '/audiobooks' : '/'} aria-label={`${audiobookMode ? 'Audiobooks' : 'Music'} home`}>
          <span className="brand-mark">M</span>
          <span>{audiobookMode ? 'Audiobooks' : 'Music'}</span>
        </NavLink>
        <nav className="top-actions" aria-label="Primary navigation">
          <div className="library-picker" onBlur={(event) => { if (!event.currentTarget.contains(event.relatedTarget)) setLibraryMenuOpen(false) }}>
            <button className="library-picker-trigger" type="button" aria-haspopup="menu" aria-expanded={libraryMenuOpen} onClick={() => setLibraryMenuOpen((open) => !open)}>
              {audiobookMode ? 'Audiobooks' : 'Music'}
              <ChevronDown aria-hidden="true" />
            </button>
            {libraryMenuOpen && <div className="library-picker-menu" role="menu" aria-label="Library type">
              <button type="button" role="menuitemradio" aria-checked={library === 'music'} onClick={() => selectLibrary('music')}>Music</button>
              <button type="button" role="menuitemradio" aria-checked={library === 'audiobooks'} onClick={() => selectLibrary('audiobooks')}>Audiobooks</button>
            </div>}
          </div>
          <NavLink className="nav-button" to={audiobookMode ? '/audiobooks/search' : '/search'} aria-label="Search">
            <Search /> <span>Search</span>
          </NavLink>
          <NavLink className="icon-button" to={audiobookMode ? '/audiobooks/settings' : '/settings'} aria-label="Settings">
            <Settings />
          </NavLink>
        </nav>
      </header>

      <aside className="side-nav" aria-label="Library navigation">
        {audiobookMode ? <>
          <NavLink end to="/audiobooks"><Home /> Home</NavLink>
          <NavLink to="/audiobooks/authors"><Library /> Authors</NavLink>
          <NavLink to="/audiobooks/all"><BookOpen /> Audiobooks</NavLink>
          <NavLink to="/audiobooks/genres"><Tags /> Genres</NavLink>
        </> : <>
          <NavLink to="/"><Home /> Home</NavLink>
          <NavLink to="/artists"><Library /> Artists</NavLink>
          <NavLink to="/albums"><span className="album-nav-icon">▣</span> Albums</NavLink>
          <NavLink to="/genres"><Tags /> Genres</NavLink>
        </>}
      </aside>

      <main className="content"><Outlet /></main>
      {location.pathname !== '/now-playing' && !audiobookMode && <MiniPlayer />}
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
