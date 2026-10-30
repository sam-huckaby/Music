import { Plus } from 'lucide-react'
import { Link } from 'react-router-dom'
import { playlistColor, playlistInitials, playlistPreview } from '../lib/playlists'
import type { Playlist } from '../types'

export function PlaylistCircle({ name, create = false }: { name: string; create?: boolean }) {
  return <span className={`genre-circle playlist-circle ${create ? 'playlist-circle--create' : ''}`} style={create ? undefined : { backgroundColor: playlistColor(name) }} aria-hidden="true">
    {create ? <Plus /> : playlistInitials(name)}
  </span>
}

export function PlaylistCard({ playlist }: { playlist: Playlist }) {
  return <Link className="media-card genre-card" to={`/playlists/${playlist.id}`}>
    <PlaylistCircle name={playlist.name} />
    <strong title={playlist.name}>{playlistPreview(playlist.name)}</strong>
    <span>{playlist.songCount} {playlist.songCount === 1 ? 'song' : 'songs'}</span>
  </Link>
}

export function NewPlaylistCard() {
  return <Link className="media-card genre-card" to="/playlists/new" aria-label="Create playlist">
    <PlaylistCircle name="" create />
    <strong>New playlist</strong>
    <span>Create your own</span>
  </Link>
}
