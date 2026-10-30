import { useQuery } from '@tanstack/react-query'
import { ChevronLeft, ChevronRight, LoaderCircle, Search } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { ArtistCard } from '../components/Media'
import { VirtualMediaGrid } from '../components/VirtualMediaGrid'
import { useServers } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import { ErrorPanel } from './Home'

const PAGE_SIZE = 40

export function ArtistsPage() {
  const { activeServer } = useServers()
  const [filter, setFilter] = useState('')
  const serverId = activeServer!.id
  const pageKey = `${serverId}\u0000${filter}`
  const pageKeyRef = useRef(pageKey)
  const [pagination, setPagination] = useState({ key: pageKey, page: 0 })
  const [pendingPage, setPendingPage] = useState<{ key: string, page: number } | null>(null)
  const delayRef = useRef<number | null>(null)
  const page = pagination.key === pageKey ? pagination.page : 0
  const transitioning = pendingPage?.key === pageKey
  const artists = useQuery({
    queryKey: ['music-artists', serverId],
    queryFn: ({ signal }) => subsonic.musicArtists(activeServer!, signal),
    staleTime: 5 * 60_000,
  })
  const filtered = artists.data?.filter((artist) => artist.name.toLowerCase().includes(filter.toLowerCase())) ?? []
  const visible = filtered.slice(page * PAGE_SIZE, (page + 1) * PAGE_SIZE)
  const hasNextPage = (page + 1) * PAGE_SIZE < filtered.length
  const changePage = (nextPage: number) => setPagination({ key: pageKey, page: Math.max(0, nextPage) })
  const nextPage = () => {
    if (transitioning || !hasNextPage) return
    const pending = { key: pageKey, page: page + 1 }
    setPendingPage(pending)
    delayRef.current = window.setTimeout(() => {
      if (pageKeyRef.current === pending.key) setPagination(pending)
      setPendingPage(null)
      delayRef.current = null
    }, 1000)
  }

  useEffect(() => () => {
    if (delayRef.current !== null) window.clearTimeout(delayRef.current)
  }, [])

  useEffect(() => {
    pageKeyRef.current = pageKey
  }, [pageKey])

  return (
    <div className="page library-page">
      <div className="library-heading"><div><p className="eyebrow">Library</p><h1>Artists</h1><span>{artists.data?.length ?? 0} in your collection</span></div><label className="filter-box"><Search /><input value={filter} onChange={(event) => setFilter(event.target.value)} placeholder="Filter artists" disabled={transitioning} /></label></div>
      {artists.error && <ErrorPanel error={artists.error} retry={() => void artists.refetch()} />}
      {artists.isLoading || transitioning
        ? <div className="loading-copy pagination-loading" role="status"><LoaderCircle className="spin" />{transitioning ? 'Opening the next artist page...' : 'Opening the artist index...'}</div>
        : <VirtualMediaGrid items={visible} getKey={(artist) => artist.id} renderItem={(artist) => <ArtistCard artist={artist} />} />}
      {!transitioning && <nav className="pagination" aria-label="Artist pages">
        <button className="button button--secondary" type="button" onClick={() => changePage(page - 1)} disabled={page === 0 || artists.isFetching}><ChevronLeft /> Previous</button>
        <span>Page {page + 1}</span>
        <button className="button button--secondary" type="button" onClick={nextPage} disabled={!hasNextPage || artists.isFetching}>Next <ChevronRight /></button>
      </nav>}
    </div>
  )
}
