import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, BookOpen, ChevronDown, ChevronLeft, Home, Library as LibraryIcon, ListMusic, LoaderCircle, Pause, Play, Repeat, Search, Settings as SettingsIcon, Shuffle, SkipBack, SkipForward, Tags, Trash2, X } from 'lucide-react'
import { useState } from 'react'
import { Link, NavLink, Navigate, Outlet, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { Artwork } from '../../src/components/Artwork'
import { PlayGenreButton } from '../../src/components/PlayGenreButton'
import { genreTracks } from '../../src/lib/genrePlayback'
import { ArtistLink } from '../../src/components/ArtistLink'
import { ServerForm } from '../../src/components/ServerForm'
import { formatTime } from '../../src/components/Media'
import { PlaylistPicker } from '../../src/components/PlaylistPicker'
import { Visualization } from '../../src/components/Visualization'
import { usePlayer, useQueuePlayer } from '../../src/context/PlayerContext'
import { useServers } from '../../src/context/ServerContext'
import { subsonic } from '../../src/lib/subsonic'
import { audiobookNavigation } from '../../src/lib/audiobookNavigation'
import { createId } from '../../src/lib/random'
import { HomePage } from '../../src/pages/Home'
import { SearchPage } from '../../src/pages/Search'
import { SettingsPage } from '../../src/pages/Settings'
import type { AlbumDetail, Song } from '../../src/types'
import { useBook } from './books'
import { useOffline, serverKey } from './offline'
import { CachedPlaylistCards, PlaylistSync } from './playlists'
import { usePlaylistMode } from './playlist-mode'
import { PwaSongList } from './PwaSongList'

export function Setup() {
  const { profiles, saveProfile } = useServers()
  const navigate = useNavigate()
  const [profile] = useState(() => ({ id: createId(), name: '', url: location.origin, username: '', password: '' }))
  if (profiles.length) return <Navigate to="/" replace />
  return <main className="pwa-setup">
    <span className="brand-mark brand-mark--large">M</span>
    <h1>Bring the library home.</h1>
    <p>Connect Music to your HTTPS Navidrome server. Add more servers later.</p>
    <h2>Connect a server</h2>
    <ServerForm initial={profile} onSave={(server) => { saveProfile(server); navigate('/') }} submitLabel="Enter your library" />
  </main>
}

export function Shell() {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const bookMode = pathname === '/audiobooks' || pathname.startsWith('/audiobooks/')
  const nowPlaying = pathname === '/now-playing'
  const music = usePlayer()
  const book = useBook()
  const { offline } = useOffline()
  const current = book.book ? book.book.song?.[book.chapterIndex] : music.current
  const currentMarker = book.book ? audiobookNavigation(book.book)[book.markerIndex] : null
  const showMini = !nowPlaying && Boolean(current)
  const home = bookMode ? '/audiobooks' : '/'
  const library = bookMode ? '/audiobooks/library' : '/library'
  const search = bookMode ? '/audiobooks/search' : '/search'
  const settings = bookMode ? '/audiobooks/settings' : '/settings'

  return <div className="pwa-shell">
    {!bookMode && <PlaylistSync />}
    {!nowPlaying && <header className="pwa-header">
      <Link to={home} className="pwa-brand" aria-label="Home"><span className="brand-mark">M</span></Link>
      <label className="pwa-mode"><span className="sr-only">Collection</span>
        <select value={bookMode ? 'audiobooks' : 'music'} onChange={(event) => navigate(event.target.value === 'music' ? '/' : '/audiobooks')}>
          <option value="music">Music</option><option value="audiobooks">Audiobooks</option>
        </select><ChevronDown aria-hidden="true" />
      </label>
      {offline && !bookMode && <Link to="/downloads" className="pwa-offline-badge">Offline</Link>}
    </header>}
    <main className="pwa-content"><Outlet /></main>
    {showMini && <div className="pwa-mini">
      <button className="pwa-mini-track" type="button" onClick={() => navigate(book.book ? `/audiobooks/${book.book.id}` : '/now-playing')} aria-label="Open Now Playing">
        <Artwork coverArt={current?.coverArt ?? current?.albumId ?? book.book?.coverArt} alt="" size={128} />
        <span className="pwa-mini-copy"><strong>{currentMarker?.title ?? current?.title}</strong>
          <small>{book.book ? currentMarker?.bookTitle ?? book.book.artist ?? 'Unknown author' : current?.artist ?? 'Unknown artist'}</small>
        </span>
      </button>
      <button type="button" aria-label={(book.book ? book.playing : music.playing) ? 'Pause' : 'Play'} onClick={book.book ? book.toggle : music.toggle}>
        {(book.book ? book.playing : music.playing) ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}
      </button>
      <button type="button" aria-label="Next" onClick={book.book ? () => book.marker(Math.min(audiobookNavigation(book.book!).length - 1, book.markerIndex + 1)) : music.next}><SkipForward /></button>
      <span className="pwa-mini-progress" style={{ width: `${100 * Math.min(1, (book.book ? book.position / (book.duration || 1) : music.currentTime / (music.duration || 1)))}%` }} />
    </div>}
    {!nowPlaying && <nav className="pwa-tabs" aria-label="Primary navigation">
      <NavLink end to={home}><Home /><span>Home</span></NavLink>
      <NavLink to={library} className={pathname.startsWith('/downloads') || (!bookMode && ['/artists', '/albums', '/genres', '/playlists'].some((route) => pathname.startsWith(route))) || (bookMode && ['/audiobooks/all', '/audiobooks/authors', '/audiobooks/genres'].some((route) => pathname.startsWith(route))) ? 'active' : undefined}><LibraryIcon /><span>Library</span></NavLink>
      <NavLink to={search}><Search /><span>Search</span></NavLink>
      <NavLink to={settings}><SettingsIcon /><span>Settings</span></NavLink>
    </nav>}
  </div>
}

export function Library() {
  const { pathname } = useLocation()
  const book = pathname.startsWith('/audiobooks/')
  const { offline, setOffline, albums } = useOffline()
  const server = useServers().activeServer!
  return <div className="page pwa-library"><h1>Library</h1>
    {!book && <label className="pwa-toggle">Downloaded music only <input role="switch" type="checkbox" checked={offline} onChange={(event) => setOffline(event.target.checked)} /></label>}
    {offline && !book ? <>
      <Link to="/downloads/artists"><LibraryIcon /> Downloaded artists <span>›</span></Link>
      <Link to="/downloads"><LibraryIcon /> Downloaded albums <span>›</span></Link>
      <Link to="/downloads/genres"><Tags /> Downloaded genres <span>›</span></Link>
      <Link to="/playlists"><ListMusic /> Playlists <span>›</span></Link>
      <p className="pwa-muted">{albums(server).length} albums saved on this device</p>
    </> : (book
      ? <><Link to="/audiobooks/authors"><LibraryIcon /> Authors <span>›</span></Link><Link to="/audiobooks/all"><BookOpen /> Audiobooks <span>›</span></Link><Link to="/audiobooks/genres"><Tags /> Genres <span>›</span></Link></>
      : <><Link to="/artists"><LibraryIcon /> Artists <span>›</span></Link><Link to="/albums"><ListMusic /> Albums <span>›</span></Link><Link to="/genres"><Tags /> Genres <span>›</span></Link><Link to="/playlists"><ListMusic /> Playlists <span>›</span></Link></>)}
  </div>
}

export function MusicHome() {
  const { server, offline, cached, readOnly } = usePlaylistMode()
  if (!readOnly) return <HomePage />
  const saved = offline.albums(server)
  return <div className="page pwa-offline-home"><h1>Your music, wherever you go.</h1>
    <p className="pwa-muted">{offline.offline ? 'Downloaded music only' : 'Server unavailable · cached music'}</p>
    <div className="section-heading"><h2>Downloaded albums</h2><Link to="/downloads">See all ›</Link></div>
    <div className="media-row">{saved.slice(0, 16).map((album) => <div className="media-card" key={album.id}>
      <Link className="media-card-album" to={`/albums/${album.id}`}><Artwork coverArt={album.coverArt ?? album.id} alt="" /><strong>{album.name}</strong></Link>
      <ArtistLink name={album.artist} id={album.artistId} />
    </div>)}</div>
    <div className="section-heading"><h2>Artists</h2><Link to="/downloads/artists">See all ›</Link></div>
    <p className="pwa-muted">{new Set(saved.map((album) => album.artist)).size} artists available offline</p>
    <div className="section-heading"><h2>Playlists</h2><Link to="/playlists">See all ›</Link></div>
    <div className="media-row"><CachedPlaylistCards playlists={cached.slice(0, 15)} /></div>
    {!saved.length && <p>Open an album while connected to save music for offline listening.</p>}
  </div>
}

export function OfflineLibrary() {
  const server = useServers().activeServer!
  const { albums } = useOffline()
  const saved = albums(server)
  return <div className="page pwa-offline-library"><h1>Downloaded albums</h1><p className="pwa-muted">Listen without a connection.</p>
    <div className="media-grid">{saved.map((album) => <div className="media-card" key={album.id}>
      <Link className="media-card-album" to={`/albums/${album.id}`}><Artwork coverArt={album.coverArt ?? album.id} alt="" /><strong>{album.name}</strong></Link>
      <ArtistLink name={album.artist} id={album.artistId} />
    </div>)}</div>
    {!saved.length && <p className="pwa-muted">No downloads yet. Open an album to save it.</p>}
  </div>
}

function downloadedArtists(albums: AlbumDetail[]) {
  const artists = new Map<string, { id: string; name: string; cover?: string; count: number }>()
  for (const album of albums) {
    const id = album.artistId ?? `name:${album.artist ?? 'Unknown artist'}`
    const artist = artists.get(id) ?? { id, name: album.artist ?? 'Unknown artist', cover: album.coverArt, count: 0 }
    artist.count += 1
    artists.set(id, artist)
  }
  return [...artists.values()].sort((a, b) => a.name.localeCompare(b.name))
}

export function OfflineArtists() {
  const server = useServers().activeServer!
  const artists = downloadedArtists(useOffline().albums(server))
  return <div className="page"><h1>Downloaded artists</h1><div className="media-grid">{artists.map((artist) => <Link className="media-card" to={`/downloads/artists/${encodeURIComponent(artist.id)}`} key={artist.id}>
    <Artwork coverArt={artist.cover} alt="" round /><strong>{artist.name}</strong><span>{artist.count} albums</span>
  </Link>)}</div></div>
}

export function OfflineArtist() {
  const { artistId = '' } = useParams()
  const server = useServers().activeServer!
  const albums = useOffline().albums(server).filter((album) => (album.artistId ?? `name:${album.artist ?? 'Unknown artist'}`) === artistId)
  return <div className="page"><h1>{albums[0]?.artist ?? 'Artist'}</h1><div className="media-grid">{albums.map((album) => <Link className="media-card" to={`/albums/${album.id}`} key={album.id}><Artwork coverArt={album.coverArt ?? album.id} alt="" /><strong>{album.name}</strong></Link>)}</div></div>
}

export function OfflineGenres() {
  const server = useServers().activeServer!
  const genres = [...new Set(useOffline().albums(server).map((album) => album.genre).filter((genre): genre is string => Boolean(genre)))].sort()
  return <div className="page pwa-library"><h1>Downloaded genres</h1>{genres.map((genre) => <Link key={genre} to={`/downloads/genres/${encodeURIComponent(genre)}`}><Tags /> {genre} <span>›</span></Link>)}</div>
}

export function OfflineGenre() {
  const { genreName = '' } = useParams()
  const server = useServers().activeServer!
  const albums = useOffline().albums(server).filter((album) => album.genre === genreName)
  return <div className="page"><h1>{genreName}</h1><PlayGenreButton identity={`${server.id}:${genreName}:offline`} load={async () => genreTracks(albums)} /><div className="media-grid">{albums.map((album) => <Link className="media-card" to={`/albums/${album.id}`} key={album.id}><Artwork coverArt={album.coverArt ?? album.id} alt="" /><strong>{album.name}</strong></Link>)}</div></div>
}

export function MusicSearch() {
  const [params] = useSearchParams()
  const { offline, albums, tracks } = useOffline()
  const server = useServers().activeServer!
  const [query, setQuery] = useState('')
  if (!offline) return <SearchPage key={params.get('artist') ?? ''} initialQuery={params.get('artist') ?? ''} />
  const needle = query.trim().toLocaleLowerCase()
  const matches = albums(server).filter((album) => `${album.name} ${album.artist ?? ''}`.toLocaleLowerCase().includes(needle))
  const songs = tracks.filter((item) => item.server === serverKey(server) && item.state === 'saved' && `${item.song.title} ${item.song.artist ?? ''}`.toLocaleLowerCase().includes(needle))
  return <div className="page pwa-search"><label className="pwa-search-box"><Search /><input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search downloads" /></label>
    {needle && <><h2>Albums</h2><div className="media-grid">{matches.map((album) => <Link key={album.id} className="media-card" to={`/albums/${album.id}`}><Artwork coverArt={album.coverArt ?? album.id} alt="" /><strong>{album.name}</strong></Link>)}</div>
      <h2>Songs</h2><PwaSongList songs={songs.map((item) => item.song)} album={null} /></>}
  </div>
}

export function Settings() {
  const server = useServers().activeServer!
  const queryClient = useQueryClient()
  const { tracks, clear, saveSong } = useOffline()
  const items = tracks.filter((item) => item.server === serverKey(server))
  const [confirm, setConfirm] = useState(false)
  const pending = items.filter((item) => item.state === 'queued' || item.state === 'downloading').length
  const failed = items.filter((item) => item.state === 'failed')
  return <>
    <SettingsPage />
    <section className="page pwa-download-settings"><h2>Offline listening</h2>
      <p>{items.filter((item) => item.state === 'saved').length} saved · {pending} pending · {failed.length} failed · {Math.round(items.reduce((total, item) => total + item.bytes, 0) / 1_048_576)} MB</p>
      {failed.map((item) => <div className="pwa-download-row" key={item.key}><span>{item.song.title} · {item.error}</span><button type="button" onClick={() => void saveSong(server, item.song, item.album, item.fromAlbum)}>Retry</button></div>)}
      <button className="button button--secondary" disabled={!items.length} type="button" onClick={() => setConfirm(true)}>Clear downloads</button>
      {confirm && <div className="modal-backdrop"><section className="modal" role="dialog" aria-modal="true"><h2>Clear downloads?</h2><p>This removes songs and artwork saved for {server.name}.</p><div className="pwa-dialog-actions"><button type="button" onClick={() => setConfirm(false)}>Cancel</button><button type="button" className="pwa-danger" onClick={() => { void clear(server).then(() => { queryClient.clear(); setConfirm(false) }) }}>Clear downloads</button></div></section></div>}
    </section>
  </>
}

export function AlbumDetail() {
  const { albumId = '' } = useParams()
  const navigate = useNavigate()
  const { playQueue } = useQueuePlayer()
  const server = useServers().activeServer!
  const { offline, albums, saveAlbum, removeAlbum, state } = useOffline()
  const saved = albums(server).find((album) => album.id === albumId)
  const album = useQuery({ queryKey: ['pwa-album', server.id, albumId], queryFn: ({ signal }) => subsonic.album(server, albumId, signal), enabled: !offline })
  const item = offline ? saved : (album.data ?? saved)
  if (!item && album.error) return <div className="page error-panel">Album unavailable. <button type="button" onClick={() => void album.refetch()}>Retry</button></div>
  if (!item) return <div className="page loading-copy">Opening this album...</div>
  const songs = item.song ?? []
  const allSaved = songs.length > 0 && songs.every((song) => state(server, song) === 'saved')
  return <div className="page detail-page pwa-album-detail">
    <button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button>
    <header className="album-hero"><Artwork coverArt={item.coverArt ?? item.id} alt={`${item.name} cover`} size={512} />
      <div><p className="eyebrow">Album</p><h1>{item.name}</h1><p><ArtistLink name={item.artist} id={item.artistId} /></p><span className="pwa-muted">{songs.length} songs</span>
        <div className="pwa-album-actions"><button className="button" type="button" onClick={() => playQueue(songs)} disabled={!songs.length}><Play /> Play album</button>
          <button className="button button--secondary" type="button" onClick={() => allSaved ? void removeAlbum(server, item) : void saveAlbum(server, item)} disabled={offline && !allSaved}>
            {allSaved ? <Trash2 /> : <ArrowDown />} {allSaved ? 'Remove download' : 'Download album'}
          </button></div>
      </div>
    </header>
    <PwaSongList songs={songs} album={item} />
  </div>
}

export function NowPlaying() {
  const navigate = useNavigate()
  const music = usePlayer()
  const [queueOpen, setQueueOpen] = useState(false)
  const [visualOpen, setVisualOpen] = useState(false)
  const song = music.current
  if (!song) return <div className="page empty-state"><ListMusic /><h1>Nothing playing yet</h1><Link className="button" to="/">Browse music</Link></div>
  return <div className="pwa-now">
    <div className="pwa-now-header"><button type="button" aria-label="Close now playing" onClick={() => navigate(-1)}><ChevronDown /></button><span>NOW PLAYING</span><button type="button" aria-label="Open queue" onClick={() => setQueueOpen(true)}><ListMusic /></button></div>
    <button className="pwa-now-cover" type="button" aria-label="Open visualization" onClick={() => setVisualOpen(true)}><Artwork coverArt={song.coverArt ?? song.albumId} alt="" size={700} /></button>
    <div className="pwa-now-copy"><h1>{song.title}</h1><p><ArtistLink name={song.artist} id={song.artistId} /> · {song.albumId
      ? <Link to={`/albums/${encodeURIComponent(song.albumId)}`}>{song.album}</Link> : song.album}</p></div>
    <div className="pwa-seek"><input aria-label="Track position" type="range" min="0" max={Math.max(1, music.duration)} value={Math.min(music.currentTime, music.duration || 1)} onChange={(event) => music.seek(Number(event.target.value))} /><span>{formatTime(music.currentTime)}</span><span>-{formatTime(Math.max(0, music.duration - music.currentTime))}</span></div>
    <div className="pwa-transport"><button type="button" aria-label="Repeat" aria-pressed={music.repeatEnabled} onClick={music.toggleRepeat}><Repeat /></button><button type="button" aria-label="Previous" onClick={music.previous}><SkipBack /></button>
      <button type="button" className="pwa-primary-play" aria-label={music.playing ? 'Pause' : 'Play'} onClick={music.toggle}>{music.loading ? <LoaderCircle className="spin" /> : music.playing ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button>
      <button type="button" aria-label="Next" onClick={music.next}><SkipForward /></button><button type="button" aria-label="Shuffle" aria-pressed={music.shuffleEnabled} onClick={music.toggleShuffle}><Shuffle /></button></div>
    {music.error && <p role="alert" className="player-error">{music.error}</p>}
    {queueOpen && <QueueSheet onClose={() => setQueueOpen(false)} />}
    {visualOpen && <Visualization coverArt={song.coverArt ?? song.albumId} alt="Album cover" onClose={() => setVisualOpen(false)} />}
  </div>
}

function QueueSheet({ onClose }: { onClose: () => void }) {
  const { queue, queueIndex, queueOccurrenceIds, pendingCount, playQueueIndex, removeFromQueue, moveInQueue, clearUpcoming } = useQueuePlayer()
  const { readOnly } = usePlaylistMode()
  const [playlistSong, setPlaylistSong] = useState<Song | null>(null)
  return <div className="pwa-sheet-backdrop" role="presentation" onClick={onClose}>
    <section className="pwa-queue-sheet" role="dialog" aria-modal="true" aria-label="Queue" onClick={(event) => event.stopPropagation()}>
      <header><h2>Queue</h2><button type="button" onClick={clearUpcoming} disabled={queueIndex >= queue.length - 1}>Clear queue</button><button type="button" aria-label="Close queue" onClick={onClose}><X /></button></header>
      <p className="eyebrow">Now playing</p><p>{queue[queueIndex]?.title}</p><p className="eyebrow">Up next · {queue.length - queueIndex - 1 + pendingCount}{pendingCount > 0 ? ' · next 200 shown' : ''}</p>
      <ol>{queue.slice(queueIndex + 1).map((song, offset) => {
        const at = queueIndex + offset + 1
        return <li key={queueOccurrenceIds[at]}><button type="button" onClick={() => playQueueIndex(at)}>{song.title}</button>
          <button type="button" aria-label={`Add ${song.title} to playlist`} disabled={readOnly} onClick={() => setPlaylistSong(song)}><ListMusic /></button>
          <button type="button" aria-label={`Move up ${song.title}`} disabled={at === queueIndex + 1} onClick={() => moveInQueue(at, -1)}><ArrowUp /></button>
          <button type="button" aria-label={`Move down ${song.title}`} disabled={at === queue.length - 1} onClick={() => moveInQueue(at, 1)}><ChevronDown /></button>
          <button type="button" aria-label={`Remove ${song.title}`} onClick={() => removeFromQueue(at)}><X /></button></li>
      })}</ol>
      {playlistSong && <PlaylistPicker song={playlistSong} onClose={() => setPlaylistSong(null)} />}
      {queueIndex + 1 >= queue.length && <p className="pwa-muted">Nothing else queued.</p>}
    </section>
  </div>
}
