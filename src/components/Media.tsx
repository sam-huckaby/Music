/* oxlint-disable react/only-export-components */
import { ListMusic, ListPlus } from 'lucide-react'
import { useState } from 'react'
import { useWindowVirtualizer } from '@tanstack/react-virtual'
import { Link } from 'react-router-dom'
import { useQueuePlayer } from '../context/PlayerContext'
import type { Album, Artist, Genre, Song } from '../types'
import { genreColor, genreInitials } from '../lib/genres'
import { ActionMenu } from './ActionMenu'
import { Artwork } from './Artwork'
import { ArtistLink } from './ArtistLink'
import { PlaylistPicker } from './PlaylistPicker'

export function AlbumCard({ album }: { album: Album }) {
  return (
    <div className="media-card">
      <Link className="media-card-album" to={`/albums/${album.id}`}>
        <Artwork coverArt={album.coverArt ?? album.id} alt={`${album.name} cover`} />
        <strong>{album.name}</strong>
      </Link>
      <ArtistLink name={album.artist} id={album.artistId} />
    </div>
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

export function GenreCard({ genre }: { genre: Genre }) {
  return (
    <Link className="media-card genre-card" to={`/genres/${encodeURIComponent(genre.value)}`}>
      <span className="genre-circle" style={{ backgroundColor: genreColor(genre.value) }} aria-hidden="true">
        {genreInitials(genre.value)}
      </span>
      <strong>{genre.value}</strong>
      <span>{genre.albumCount} {genre.albumCount === 1 ? 'album' : 'albums'}</span>
    </Link>
  )
}

export function SongList({
  songs,
  label = 'Songs',
  getSubtitle,
  playlistActionsEnabled = true,
}: {
  songs: Song[]
  label?: string
  getSubtitle?: (song: Song) => string
  playlistActionsEnabled?: boolean
}) {
  const { playQueue, addToQueue, current, playing, queueFull } = useQueuePlayer()
  const [playlistSong, setPlaylistSong] = useState<Song | null>(null)
  const [listElement, setListElement] = useState<HTMLOListElement | null>(null)
  const virtualized = songs.length > 80
  const scrollMargin = listElement?.offsetTop ?? 0
  const virtualizer = useWindowVirtualizer({
    count: virtualized ? songs.length : 0,
    estimateSize: () => 62,
    overscan: 8,
    scrollMargin,
  })
  const rows = virtualized
    ? virtualizer.getVirtualItems().map((row) => ({ index: row.index, row }))
    : songs.map((_, index) => ({ index, row: null }))

  return (
    <ol
      ref={virtualized ? setListElement : undefined}
      className={`song-list ${virtualized ? 'song-list--virtual' : ''}`}
      style={virtualized ? { height: virtualizer.getTotalSize() } : undefined}
      aria-label={label}
    >
      {rows.map(({ index, row }) => {
        const song = songs[index]
        const active = current?.id === song.id
        return (
          <li
            key={`${index}-${song.id}`}
            className={active ? 'is-playing' : ''}
            data-index={row?.index}
            ref={row ? virtualizer.measureElement : undefined}
            style={row ? { transform: `translateY(${row.start - scrollMargin}px)` } : undefined}
          >
            <div className="song-main">
              <span className="song-number">
                {active && playing ? <span className="playing-bars">|||</span> : (song.track ?? index + 1)}
              </span>
              <span className="song-copy">
                <button className="song-play" type="button" onClick={() => playQueue(songs, index)}><strong>{song.title}</strong></button>
                {getSubtitle ? <span>{getSubtitle(song)}</span> : song.artist
                  ? <ArtistLink name={song.artist} id={song.artistId} />
                  : <span>{song.album ?? 'Unknown artist'}</span>}
              </span>
            </div>
            <span className="song-duration">{formatTime(song.duration ?? 0)}</span>
            <ActionMenu
              label={`More options for ${song.title}`}
              items={[
                {
                  label: queueFull ? 'Queue full (200)' : 'Add to queue',
                  icon: <ListPlus />,
                  disabled: queueFull,
                  onSelect: () => addToQueue(song),
                },
                ...(playlistActionsEnabled ? [{ label: 'Add to playlist', icon: <ListMusic />, onSelect: () => setPlaylistSong(song) }] : []),
              ]}
            />
          </li>
        )
      })}
      {!songs.length && (
        <li className="empty-row">
          <ListPlus aria-hidden="true" /> No songs found
        </li>
      )}
      {playlistSong && <PlaylistPicker song={playlistSong} onClose={() => setPlaylistSong(null)} />}
    </ol>
  )
}

export function formatTime(seconds: number) {
  if (!Number.isFinite(seconds)) return '0:00'
  const minutes = Math.floor(seconds / 60)
  return `${minutes}:${Math.floor(seconds % 60).toString().padStart(2, '0')}`
}
