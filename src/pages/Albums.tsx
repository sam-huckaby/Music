import { useInfiniteQuery } from '@tanstack/react-query'
import { AlbumCard } from '../components/Media'
import { useServers } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import { ErrorPanel } from './Home'

const PAGE_SIZE = 40

export function AlbumsPage() {
  const { activeServer } = useServers()
  const albums = useInfiniteQuery({
    queryKey: ['albums', activeServer!.id, 'alphabetical'],
    initialPageParam: 0,
    queryFn: ({ pageParam }) => subsonic.albums(activeServer!, 'alphabeticalByName', PAGE_SIZE, pageParam),
    getNextPageParam: (lastPage, pages) => lastPage.length === PAGE_SIZE ? pages.length * PAGE_SIZE : undefined,
  })
  const visible = albums.data?.pages.flat() ?? []

  return (
    <div className="page library-page">
      <div className="library-heading"><div><p className="eyebrow">Library</p><h1>Albums</h1><span>Alphabetical collection</span></div></div>
      {albums.error && <ErrorPanel error={albums.error} retry={() => void albums.refetch()} />}
      <div className="media-grid">{visible.map((album) => <AlbumCard album={album} key={album.id} />)}</div>
      {albums.isLoading && <div className="loading-copy">Opening the album shelves...</div>}
      {albums.hasNextPage && <button className="button load-more" type="button" onClick={() => void albums.fetchNextPage()} disabled={albums.isFetchingNextPage}>{albums.isFetchingNextPage ? 'Loading...' : 'Load more albums'}</button>}
    </div>
  )
}
