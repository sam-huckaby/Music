import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { ChevronLeft } from 'lucide-react'
import { useNavigate, useParams } from 'react-router-dom'
import { AlbumCard, SongList } from '../components/Media'
import { useServers } from '../context/ServerContext'
import { ARTIST_SONG_PAGE_SIZE, songArtistRoles, subsonic, type ArtistSongCursor } from '../lib/subsonic'
import type { Album } from '../types'
import { ErrorPanel } from './Home'

export function ArtistPage() {
  const { artistId = '' } = useParams()
  const navigate = useNavigate()
  const { activeServer } = useServers()
  const artist = useQuery({ queryKey: ['artist', activeServer!.id, artistId], queryFn: ({ signal }) => subsonic.artist(activeServer!, artistId, signal) })
  const initialSongCursor: ArtistSongCursor = { query: artist.data?.name ?? '', offset: 0, broad: false }
  const songs = useInfiniteQuery({
    queryKey: ['artist-songs', activeServer!.id, artistId],
    initialPageParam: initialSongCursor,
    queryFn: ({ pageParam, signal }) => subsonic.artistSongPage(activeServer!, artistId, pageParam, signal),
    getNextPageParam: (lastPage, pages): ArtistSongCursor | undefined => {
      if (lastPage.scanned === ARTIST_SONG_PAGE_SIZE) {
        return { ...lastPage.cursor, offset: lastPage.cursor.offset + ARTIST_SONG_PAGE_SIZE }
      }
      const hasMatches = pages.some((page) => page.songs.length > 0)
      return !lastPage.cursor.broad && !hasMatches
        ? { query: '', offset: 0, broad: true }
        : undefined
    },
    enabled: Boolean(artist.data),
    gcTime: 60_000,
  })

  if (artist.error) return <div className="page"><ErrorPanel error={artist.error} retry={() => void artist.refetch()} /></div>
  if (!artist.data) return <div className="loading-copy page">Finding this artist...</div>
  const albums = artist.data.album ?? []
  const songPages = songs.data?.pages ?? []
  const connectedSongs = Array.from(new Map(
    songPages.flatMap((page) => page.songs).map((song) => [song.id, song]),
  ).values())
  const ownedAlbumIds = new Set(albums.map((album) => album.id))
  const appearances = Array.from(new Map(
    connectedSongs.flatMap((song): Array<[string, Album]> => {
      if (!song.albumId || !song.album || ownedAlbumIds.has(song.albumId)) return []
      return [[song.albumId, {
        id: song.albumId,
         name: song.album,
         artist: song.artist,
         artistId: song.artistId,
         coverArt: song.coverArt,
        year: song.year,
      }]]
    }),
  ).values())
  const lastSongPage = songPages[songPages.length - 1]
  const nextSearchIsBroad = lastSongPage?.scanned !== ARTIST_SONG_PAGE_SIZE
    && !lastSongPage?.cursor.broad
    && connectedSongs.length === 0

  return (
    <div className="page detail-page">
      <button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button>
      <header className="artist-hero"><div><p className="eyebrow">Artist</p><h1>{artist.data.name}</h1><p>{albums.length} albums · {connectedSongs.length} connected songs loaded</p></div></header>
      {!!albums.length && <section className="artist-section"><h2>Albums</h2><div className="media-grid">{albums.map((album) => <AlbumCard album={album} key={album.id} />)}</div></section>}
      {!!appearances.length && <section className="artist-section"><h2>Appears on</h2><div className="media-grid">{appearances.map((album) => <AlbumCard album={album} key={album.id} />)}</div></section>}
      <section className="artist-section">
        <h2>Connected songs</h2>
        {songs.error && <ErrorPanel error={songs.error} retry={() => void songs.refetch()} />}
        {songs.isLoading
          ? <div className="loading-copy">Tracing this artist through your library...</div>
          : connectedSongs.length
            ? <SongList
                songs={connectedSongs}
                label={`Songs connected to ${artist.data.name}`}
                getSubtitle={(song) => [song.album ?? 'Unknown album', ...songArtistRoles(song, artist.data.id)].join(' · ')}
              />
            : !songs.hasNextPage && !songs.error && <div className="artist-orphan"><h3>No accessible music</h3><p>Navidrome knows this artist name, but no current song or album references it. The entry may come from removed media, hidden library permissions, or older tags.</p></div>}
        {songs.hasNextPage && <button className="button load-more" type="button" onClick={() => void songs.fetchNextPage()} disabled={songs.isFetchingNextPage}>{songs.isFetchingNextPage ? 'Searching...' : nextSearchIsBroad ? 'Find more credits' : 'Load more connected songs'}</button>}
      </section>
    </div>
  )
}
