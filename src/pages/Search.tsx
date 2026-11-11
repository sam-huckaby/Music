import { useDeferredValue, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Search, X } from 'lucide-react'
import { useSearchParams } from 'react-router-dom'
import { AlbumCard, ArtistCard, SongList } from '../components/Media'
import { useServers } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import { ErrorPanel } from './Home'

export function SearchPage({ initialQuery = '' }: { initialQuery?: string }) {
  const { activeServer } = useServers()
  const [params] = useSearchParams()
  const [query, setQuery] = useState(() => initialQuery || params.get('artist') || '')
  const deferredQuery = useDeferredValue(query.trim())
  const results = useQuery({
    queryKey: ['search', activeServer!.id, deferredQuery],
    queryFn: ({ signal }) => subsonic.searchWithGenres(activeServer!, deferredQuery, 30, signal),
    enabled: deferredQuery.length >= 2,
    gcTime: 30_000,
  })
  const total = results.data
    ? results.data.artist.length + results.data.album.length + results.data.song.length
    : 0

  return (
    <div className="page search-page">
      <div className="search-box">
        <Search aria-hidden="true" />
        <input
          autoFocus
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder="Songs, albums, and artists"
          aria-label="Search your library"
        />
        {query && <button type="button" onClick={() => setQuery('')} aria-label="Clear search"><X /></button>}
      </div>

      {query.length < 2 && (
        <div className="search-prompt"><span>⌁</span><h1>Find something worth hearing.</h1><p>Search across your entire Navidrome library.</p></div>
      )}
      {results.isLoading && <div className="loading-copy">Searching your shelves...</div>}
      {results.error && <ErrorPanel error={results.error} retry={() => void results.refetch()} />}
      {results.data && total === 0 && <div className="empty-state"><h2>No matches</h2><p>Try a different title, artist, or album.</p></div>}

      {!!results.data?.artist.length && <ResultSection title="Artists"><div className="media-grid compact-grid">{results.data.artist.map((artist) => <ArtistCard artist={artist} key={artist.id} />)}</div></ResultSection>}
      {!!results.data?.album.length && <ResultSection title="Albums"><div className="media-grid compact-grid">{results.data.album.map((album) => <AlbumCard album={album} key={album.id} />)}</div></ResultSection>}
      {!!results.data?.song.length && <ResultSection title="Songs"><SongList songs={results.data.song} label="Song search results" /></ResultSection>}
    </div>
  )
}

function ResultSection({ title, children }: { title: string; children: React.ReactNode }) {
  return <section className="result-section"><h2>{title}</h2>{children}</section>
}
