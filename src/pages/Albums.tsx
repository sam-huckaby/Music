import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query'
import { ChevronLeft, ChevronRight } from 'lucide-react'
import { useEffect, useState } from 'react'
import { AlbumCard } from '../components/Media'
import { useServers } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import { ErrorPanel } from './Home'

const PAGE_SIZE = 40

export function AlbumsPage() {
  const { activeServer } = useServers()
  const queryClient = useQueryClient()
  const serverId = activeServer!.id
  const [pagination, setPagination] = useState({ serverId, page: 0 })
  const page = pagination.serverId === serverId ? pagination.page : 0
  const albums = useQuery({
    queryKey: ['albums', serverId, 'alphabetical', page],
    queryFn: ({ signal }) => subsonic.getAlbumList2(activeServer!, 'alphabeticalByName', PAGE_SIZE + 1, page * PAGE_SIZE, undefined, signal),
    placeholderData: keepPreviousData,
  })
  const pageData = albums.data ?? []
  const visible = pageData.slice(0, PAGE_SIZE)
  const hasNextPage = pageData.length > PAGE_SIZE

  useEffect(() => {
    queryClient.removeQueries({
      predicate: (query) => query.queryKey[0] === 'albums'
        && query.queryKey[1] === serverId
        && query.queryKey[2] === 'alphabetical'
        && typeof query.queryKey[3] === 'number'
        && Math.abs(query.queryKey[3] - page) > 1,
    })
  }, [page, queryClient, serverId])

  const changePage = (nextPage: number) => setPagination({ serverId, page: Math.max(0, nextPage) })

  return (
    <div className="page library-page">
      <div className="library-heading"><div><p className="eyebrow">Library</p><h1>Albums</h1><span>Alphabetical collection</span></div></div>
      {albums.error && <ErrorPanel error={albums.error} retry={() => void albums.refetch()} />}
      <div className="media-grid">{visible.map((album) => <AlbumCard album={album} key={album.id} />)}</div>
      {albums.isLoading && <div className="loading-copy">Opening the album shelves...</div>}
      <nav className="pagination" aria-label="Album pages">
        <button className="button button--secondary" type="button" onClick={() => changePage(page - 1)} disabled={page === 0 || albums.isFetching}><ChevronLeft /> Previous</button>
        <span>Page {page + 1}</span>
        <button className="button button--secondary" type="button" onClick={() => changePage(page + 1)} disabled={!hasNextPage || albums.isFetching}>Next <ChevronRight /></button>
      </nav>
    </div>
  )
}
