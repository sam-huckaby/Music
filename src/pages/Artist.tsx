import { useQuery } from '@tanstack/react-query'
import { ChevronLeft } from 'lucide-react'
import { useNavigate, useParams } from 'react-router-dom'
import { AlbumCard, SongList } from '../components/Media'
import { useServers } from '../context/ServerContext'
import { songArtistRoles, subsonic } from '../lib/subsonic'
import type { Album } from '../types'
import { ErrorPanel } from './Home'

export function ArtistPage() {
  const { artistId = '' } = useParams()
  const navigate = useNavigate()
  const { activeServer } = useServers()
  const artist = useQuery({ queryKey: ['artist', activeServer!.id, artistId], queryFn: () => subsonic.artist(activeServer!, artistId) })
  const songs = useQuery({
    queryKey: ['artist-songs', activeServer!.id, artistId],
    queryFn: () => subsonic.artistSongs(activeServer!, artist.data!),
    enabled: Boolean(artist.data),
  })

  if (artist.error || songs.error) return <div className="page"><ErrorPanel error={artist.error ?? songs.error} retry={() => { void artist.refetch(); void songs.refetch() }} /></div>
  if (!artist.data) return <div className="loading-copy page">Finding this artist...</div>
  const albums = artist.data.album ?? []
  const ownedAlbumIds = new Set(albums.map((album) => album.id))
  const appearances = Array.from(new Map(
    (songs.data ?? []).flatMap((song): Array<[string, Album]> => {
      if (!song.albumId || !song.album || ownedAlbumIds.has(song.albumId)) return []
      return [[song.albumId, {
        id: song.albumId,
        name: song.album,
        artist: song.artist,
        coverArt: song.coverArt,
        year: song.year,
      }]]
    }),
  ).values())
  const hasConnections = albums.length > 0 || (songs.data?.length ?? 0) > 0

  return (
    <div className="page detail-page">
      <button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button>
      <header className="artist-hero"><div><p className="eyebrow">Artist</p><h1>{artist.data.name}</h1><p>{albums.length} albums · {songs.data?.length ?? 0} songs in your library</p></div></header>
      {!!albums.length && <section className="artist-section"><h2>Albums</h2><div className="media-grid">{albums.map((album) => <AlbumCard album={album} key={album.id} />)}</div></section>}
      {!!appearances.length && <section className="artist-section"><h2>Appears on</h2><div className="media-grid">{appearances.map((album) => <AlbumCard album={album} key={album.id} />)}</div></section>}
      <section className="artist-section">
        <h2>Connected songs</h2>
        {songs.isLoading
          ? <div className="loading-copy">Tracing this artist through your library...</div>
          : hasConnections
            ? <SongList
                songs={songs.data ?? []}
                label={`Songs connected to ${artist.data.name}`}
                getSubtitle={(song) => [song.album ?? 'Unknown album', ...songArtistRoles(song, artist.data.id)].join(' · ')}
              />
            : <div className="artist-orphan"><h3>No accessible music</h3><p>Navidrome knows this artist name, but no current song or album references it. The entry may come from removed media, hidden library permissions, or older tags.</p></div>}
      </section>
    </div>
  )
}
