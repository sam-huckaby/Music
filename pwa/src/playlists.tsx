import { useEffect } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ChevronLeft, Pencil, Play } from 'lucide-react'
import { Link, Navigate, useNavigate, useParams } from 'react-router-dom'
import { formatTime } from '../../src/components/Media'
import { PlaylistCard, PlaylistCircle } from '../../src/components/PlaylistCard'
import { useQueuePlayer } from '../../src/context/PlayerContext'
import { subsonic } from '../../src/lib/subsonic'
import { ErrorPanel } from '../../src/pages/Home'
import { PlaylistEditorPage, PlaylistsPage } from '../../src/pages/Playlists'
import type { Playlist } from '../../src/types'
import { playablePlaylistSongs } from './playlist-cache'
import { usePlaylistMode } from './playlist-mode'
import { PwaSongList } from './PwaSongList'

export function PlaylistSync() {
  const { server, offline, list } = usePlaylistMode()
  const client = useQueryClient()
  const { cachePlaylists, cachePlaylist } = offline

  useEffect(() => {
    const reconnect = () => { void client.invalidateQueries({ queryKey: ['playlists', server.id] }) }
    window.addEventListener('online', reconnect)
    return () => window.removeEventListener('online', reconnect)
  }, [client, server.id])

  useEffect(() => {
    if (offline.offline || !offline.connected || !list.data || list.error) return
    const controller = new AbortController()
    const sync = async (playlists: Playlist[]) => {
      await cachePlaylists(server, playlists)
      for (const playlist of playlists) {
        if (controller.signal.aborted) break
        try {
          const detail = await subsonic.getPlaylist(server, playlist.id, controller.signal)
          if (!controller.signal.aborted) await cachePlaylist(server, detail, true)
        } catch (reason) {
          if (controller.signal.aborted) break
          // An individual unreadable playlist must not prevent caching the others.
          if (!(reason instanceof Error && reason.message.includes('not found'))) break
        }
      }
    }
    void sync(list.data).catch(() => undefined)
    return () => controller.abort()
  }, [server, offline.offline, offline.connected, list.data, list.error, cachePlaylists, cachePlaylist])
  return null
}

export function CachedPlaylistCards({ playlists }: { playlists: Playlist[] }) {
  return <>
    <div className="media-card genre-card" aria-label="Create playlist unavailable offline">
      <PlaylistCircle name="" create /><strong>New playlist</strong><span>Reconnect to create</span>
    </div>
    {playlists.map((playlist) => <PlaylistCard key={playlist.id} playlist={playlist} />)}
  </>
}

export function PwaPlaylistsPage() {
  const { cached, readOnly } = usePlaylistMode()
  if (!readOnly) return <PlaylistsPage />
  return <div className="page pwa-playlists-page">
    <header className="library-heading"><div><p className="eyebrow">Offline library</p><h1>Playlists</h1><span>Cached playlists · downloaded songs only</span></div></header>
    <div className="media-grid genre-grid"><CachedPlaylistCards playlists={cached} /></div>
    {!cached.length && <p className="playlist-hint">Open Music while connected to cache your playlists.</p>}
  </div>
}

export function PwaPlaylistDetailPage() {
  const { playlistId = '' } = useParams()
  const navigate = useNavigate()
  const { playQueue } = useQueuePlayer()
  const { server, offline, readOnly } = usePlaylistMode()
  const cachePlaylist = offline.cachePlaylist
  const detail = useQuery({
    queryKey: ['playlist', server.id, playlistId],
    queryFn: ({ signal }) => subsonic.getPlaylist(server, playlistId, signal),
    enabled: !offline.offline && offline.connected,
  })
  useEffect(() => {
    if (detail.data) void cachePlaylist(server, detail.data)
  }, [server, cachePlaylist, detail.data])
  const fallback = readOnly || Boolean(detail.error)
  const playlist = fallback ? offline.playlist(server, playlistId) : detail.data
  if (!playlist && !fallback) return <div className="page loading-copy">Opening your playlist...</div>
  if (!playlist) return <div className="page pwa-playlist-detail">
    <button className="back-button" type="button" onClick={() => navigate('/playlists')}><ChevronLeft /> Back</button>
    <ErrorPanel error={new Error('This playlist is not cached yet. Open Music while connected to save its track list.')} retry={!readOnly ? () => void detail.refetch() : undefined} />
  </div>
  const songs = fallback ? playablePlaylistSongs(playlist.entry ?? [], (song) => offline.state(server, song) === 'saved') : playlist.entry ?? []
  return <div className="page detail-page pwa-playlist-detail">
    <header className="album-hero">
      <div className="album-art-column"><button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button><PlaylistCircle name={playlist.name} /></div>
      <div><p className="eyebrow">{fallback ? 'Offline playlist' : 'Playlist'}</p><h1>{playlist.name}</h1>
        <p className="album-meta">{playlist.entry?.length ?? 0} songs{fallback ? ` · ${songs.length} downloaded` : ''} · {formatTime(playlist.duration ?? 0)}</p>
        <div className="playlist-actions"><button className="button play-album" type="button" disabled={!songs.length} onClick={() => playQueue(songs)}><Play fill="currentColor" /> Play playlist</button>
          {!fallback && playlist.readonly === false && <Link className="button button--secondary" to={`/playlists/${playlistId}/edit`} replace><Pencil /> Edit</Link>}</div>
      </div>
    </header>
    {songs.length ? <PwaSongList songs={songs} album={null} label={fallback ? `${playlist.name} downloaded songs` : `${playlist.name} track list`} allowPlaylistEdits={!fallback} /> : <p className="playlist-hint">{fallback ? 'No songs from this playlist are downloaded on this device.' : 'This playlist has no songs yet.'}</p>}
  </div>
}

export function PwaPlaylistEditorPage() {
  const { playlistId } = useParams()
  const { readOnly } = usePlaylistMode()
  return readOnly ? <Navigate to={playlistId ? `/playlists/${playlistId}` : '/playlists'} replace /> : <PlaylistEditorPage />
}
