import { useInfiniteQuery } from '@tanstack/react-query'
import { ChevronLeft } from 'lucide-react'
import { useNavigate, useParams } from 'react-router-dom'
import { AlbumCard, SongList } from '../components/Media'
import { useServers } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import { ErrorPanel } from './Home'
import { PlayGenreButton } from '../components/PlayGenreButton'
import { loadGenreTracks } from '../lib/genrePlayback'

const PAGE_SIZE = 40

export function GenrePage() {
  const { genreName = '' } = useParams()
  const { activeServer } = useServers()
  const navigate = useNavigate()
  const albums = useInfiniteQuery({
    queryKey: ['genre-albums', activeServer!.id, genreName],
    initialPageParam: 0,
    queryFn: ({ pageParam, signal }) => subsonic.getAlbumList2(activeServer!, 'byGenre', PAGE_SIZE, pageParam, genreName, signal),
    getNextPageParam: (lastPage, pages) => lastPage.length === PAGE_SIZE ? pages.length * PAGE_SIZE : undefined,
  })
  const songs = useInfiniteQuery({
    queryKey: ['genre-songs', activeServer!.id, genreName],
    initialPageParam: 0,
    queryFn: ({ pageParam, signal }) => subsonic.getSongsByGenre(activeServer!, genreName, PAGE_SIZE, pageParam, signal),
    getNextPageParam: (lastPage, pages) => lastPage.length === PAGE_SIZE ? pages.length * PAGE_SIZE : undefined,
  })
  const visibleAlbums = albums.data?.pages.flat() ?? []
  const visibleSongs = songs.data?.pages.flat() ?? []

  return (
    <div className="page detail-page">
      <button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button>
      <header className="artist-hero"><div><p className="eyebrow">Genre</p><h1>{genreName}</h1><p>{visibleAlbums.length} albums · {visibleSongs.length} songs loaded</p></div></header>
      <PlayGenreButton identity={`${activeServer!.id}:${genreName}`} load={(signal) => loadGenreTracks(activeServer!, genreName, signal)} />

      <section className="artist-section">
        <h2>Albums</h2>
        {albums.error && <ErrorPanel error={albums.error} retry={() => void albums.refetch()} />}
        {albums.isLoading
          ? <div className="loading-copy">Finding albums in this genre...</div>
          : <div className="media-grid">{visibleAlbums.map((album) => <AlbumCard album={album} key={album.id} />)}</div>}
        {albums.hasNextPage && <button className="button load-more" type="button" onClick={() => void albums.fetchNextPage()} disabled={albums.isFetchingNextPage}>{albums.isFetchingNextPage ? 'Loading...' : 'Load more albums'}</button>}
      </section>

      <section className="artist-section">
        <h2>Songs</h2>
        {songs.error && <ErrorPanel error={songs.error} retry={() => void songs.refetch()} />}
        {songs.isLoading ? <div className="loading-copy">Finding songs in this genre...</div> : <SongList songs={visibleSongs} label={`Songs in ${genreName}`} />}
        {songs.hasNextPage && <button className="button load-more" type="button" onClick={() => void songs.fetchNextPage()} disabled={songs.isFetchingNextPage}>{songs.isFetchingNextPage ? 'Loading...' : 'Load more songs'}</button>}
      </section>
    </div>
  )
}
