import { useState } from 'react'
import { formatTime } from '../../src/components/Media'
import { ArtistLink } from '../../src/components/ArtistLink'
import { PlaylistPicker } from '../../src/components/PlaylistPicker'
import { useQueuePlayer } from '../../src/context/PlayerContext'
import { useServers } from '../../src/context/ServerContext'
import type { AlbumDetail, Song } from '../../src/types'
import { useOffline } from './offline'
import { usePlaylistMode } from './playlist-mode'

export function PwaSongList({ songs, album, label = 'Songs', allowPlaylistEdits = true }: { songs: Song[]; album: AlbumDetail | null; label?: string; allowPlaylistEdits?: boolean }) {
  const { playQueue, addToQueue, queueFull } = useQueuePlayer()
  const server = useServers().activeServer!
  const { state, saveSong, removeSong, offline } = useOffline()
  const { readOnly } = usePlaylistMode()
  const [playlistSong, setPlaylistSong] = useState<Song | null>(null)
  return <ol className="pwa-song-list" aria-label={label}>{songs.map((song, index) => <li key={`${song.id}-${index}`}>
    <div className="pwa-song-title"><small>{song.track ?? index + 1}</small><span>
      <button type="button" className="pwa-song-play" onClick={() => playQueue(songs, index)}><strong>{song.title}</strong></button>
      {song.artist ? <ArtistLink name={song.artist} id={song.artistId} /> : <small>{song.album ?? 'Unknown artist'}</small>}
    </span></div>
    <span className="pwa-song-time">{formatTime(song.duration ?? 0)}</span>
    {state(server, song) && <small className="pwa-download-status">{state(server, song) === 'saved' ? 'Saved' : state(server, song)}</small>}
    <details className="pwa-song-menu"><summary aria-label={`Options for ${song.title}`}>···</summary><div>
      <button type="button" onClick={(event) => { addToQueue(song); event.currentTarget.closest('details')?.removeAttribute('open') }} disabled={queueFull}>Add to queue</button>
      <button type="button" disabled={readOnly || !allowPlaylistEdits} onClick={(event) => { event.currentTarget.closest('details')?.removeAttribute('open'); setPlaylistSong(song) }}>Add to playlist</button>
      {state(server, song) === 'saved' ? <button type="button" onClick={() => void removeSong(server, song)}>Remove download</button>
        : <button type="button" disabled={offline || !allowPlaylistEdits || state(server, song) === 'downloading'} onClick={() => void saveSong(server, song, album ?? undefined)}>Download song {state(server, song) === 'downloading' ? '…' : ''}</button>}
    </div></details>
  </li>)}{playlistSong && <PlaylistPicker song={playlistSong} onClose={() => setPlaylistSong(null)} />}</ol>
}
