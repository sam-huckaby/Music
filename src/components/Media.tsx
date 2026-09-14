/* oxlint-disable react/only-export-components */
import { ListPlus, Play } from 'lucide-react'
import { Link } from 'react-router-dom'
import { usePlayer } from '../context/PlayerContext'
import type { Album, Artist, Song } from '../types'
import { Artwork } from './Artwork'

export function AlbumCard({ album }: { album: Album }) {
  return (
    <Link className="media-card" to={`/albums/${album.id}`}>
      <Artwork coverArt={album.coverArt ?? album.id} alt={`${album.name} cover`} />
      <strong>{album.name}</strong>
      <span>{album.artist ?? 'Unknown artist'}</span>
    </Link>
  )
}

export function ArtistCard({ artist }: { artist: Artist }) {
  return (
    <Link className="media-card media-card--artist" to={`/artists/${artist.id}`}>
      <Artwork coverArt={artist.coverArt ?? artist.id} alt={artist.name} round />
      <strong>{artist.name}</strong>
      <span>{artist.albumCount ? `${artist.albumCount} albums` : 'Artist'}</span>
    </Link>
  )
}

export function SongList({
  songs,
  label = 'Songs',
  getSubtitle,
}: {
  songs: Song[]
  label?: string
  getSubtitle?: (song: Song) => string
}) {
  const { playQueue, current, playing } = usePlayer()

  return (
    <ol className="song-list" aria-label={label}>
      {songs.map((song, index) => {
        const active = current?.id === song.id
        return (
          <li key={song.id} className={active ? 'is-playing' : ''}>
            <button className="song-main" type="button" onClick={() => playQueue(songs, index)}>
              <span className="song-number">
                {active && playing ? <span className="playing-bars">|||</span> : (song.track ?? index + 1)}
              </span>
              <span className="song-copy">
                <strong>{song.title}</strong>
                <span>{getSubtitle?.(song) ?? song.artist ?? song.album ?? 'Unknown artist'}</span>
              </span>
            </button>
            <span className="song-duration">{formatTime(song.duration ?? 0)}</span>
            <button
              className="icon-button song-play"
              type="button"
              aria-label={`Play ${song.title}`}
              onClick={() => playQueue(songs, index)}
            >
              <Play fill="currentColor" />
            </button>
          </li>
        )
      })}
      {!songs.length && (
        <li className="empty-row">
          <ListPlus aria-hidden="true" /> No songs found
        </li>
      )}
    </ol>
  )
}

export function formatTime(seconds: number) {
  if (!Number.isFinite(seconds)) return '0:00'
  const minutes = Math.floor(seconds / 60)
  return `${minutes}:${Math.floor(seconds % 60).toString().padStart(2, '0')}`
}
