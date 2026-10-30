import { useQuery } from '@tanstack/react-query'
import { ArrowRight, RefreshCw } from 'lucide-react'
import { Link } from 'react-router-dom'
import { AlbumCard, ArtistCard, GenreCard } from '../components/Media'
import { NewPlaylistCard, PlaylistCard } from '../components/PlaylistCard'
import { useServers } from '../context/ServerContext'
import { pickHomeGenres } from '../lib/genres'
import { subsonic } from '../lib/subsonic'
import type { Artist } from '../types'

function spreadArtists(artists: Artist[], count: number) {
  if (artists.length <= count) return artists
  const step = artists.length / count
  return Array.from({ length: count }, (_, index) => artists[Math.floor(index * step)])
}

export function HomePage() {
  const { activeServer } = useServers()
  const server = activeServer!
  const artists = useQuery({
    queryKey: ['music-artists', server.id],
    queryFn: ({ signal }) => subsonic.musicArtists(server, signal),
    staleTime: 5 * 60_000,
  })
  const recent = useQuery({
    queryKey: ['albums', server.id, 'recent'],
    queryFn: ({ signal }) => subsonic.getAlbumList2(server, 'recent', 100, 0, undefined, signal),
  })
  const genres = useQuery({
    queryKey: ['genres', server.id],
    queryFn: ({ signal }) => subsonic.getGenres(server, signal),
  })
  const newest = useQuery({
    queryKey: ['albums', server.id, 'newest'],
    queryFn: ({ signal }) => subsonic.getAlbumList2(server, 'newest', 16, 0, undefined, signal),
  })
  const playlists = useQuery({
    queryKey: ['playlists', server.id],
    queryFn: ({ signal }) => subsonic.getPlaylists(server, signal),
  })
  const error = artists.error ?? recent.error ?? genres.error ?? newest.error ?? playlists.error

  return (
    <div className="page home-page">
      {error && <ErrorPanel error={error} retry={() => { void artists.refetch(); void recent.refetch(); void genres.refetch(); void newest.refetch(); void playlists.refetch() }} />}

      <MediaSection title="Recently played" to="/albums" loading={recent.isLoading}>
        {recent.data?.slice(0, 16).map((album) => <AlbumCard album={album} key={album.id} />)}
      </MediaSection>

      <MediaSection title="Across your library" to="/artists" loading={artists.isLoading}>
        {spreadArtists(artists.data ?? [], 16).map((artist) => <ArtistCard artist={artist} key={artist.id} />)}
      </MediaSection>

      <MediaSection title="Pick a genre" to="/genres" loading={genres.isLoading || recent.isLoading}>
        {pickHomeGenres(recent.data ?? [], genres.data ?? []).map((genre) => <GenreCard genre={genre} key={genre.value} />)}
      </MediaSection>

      <MediaSection title="Playlists" to="/playlists" loading={playlists.isLoading}>
        <NewPlaylistCard />
        {playlists.data?.map((playlist) => <PlaylistCard playlist={playlist} key={playlist.id} />)}
      </MediaSection>

      <MediaSection title="New to the shelf" to="/albums" loading={newest.isLoading}>
        {newest.data?.map((album) => <AlbumCard album={album} key={album.id} />)}
      </MediaSection>
    </div>
  )
}

function MediaSection({
  title,
  to,
  loading,
  children,
}: {
  title: string
  to: string
  loading: boolean
  children: React.ReactNode
}) {
  return (
    <section className="media-section">
      <div className="section-heading">
        <h2>{title}</h2>
        <Link to={to}>See all <ArrowRight /></Link>
      </div>
      <div className="media-row">
        {loading ? Array.from({ length: 7 }, (_, index) => <div className="media-card-skeleton" key={index} />) : children}
      </div>
    </section>
  )
}

export function ErrorPanel({ error, retry }: { error: unknown; retry?: () => void }) {
  return (
    <div className="error-panel" role="alert">
      <span>{error instanceof Error ? error.message : 'Something went wrong.'}</span>
      {retry && <button type="button" onClick={retry}><RefreshCw /> Retry</button>}
    </div>
  )
}
