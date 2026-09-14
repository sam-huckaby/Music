import { useQuery } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { useState } from 'react'
import { ArtistCard } from '../components/Media'
import { useServers } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import { ErrorPanel } from './Home'

export function ArtistsPage() {
  const { activeServer } = useServers()
  const [filter, setFilter] = useState('')
  const artists = useQuery({
    queryKey: ['artists', activeServer!.id],
    queryFn: () => subsonic.artists(activeServer!),
  })
  const visible = artists.data?.filter((artist) => artist.name.toLowerCase().includes(filter.toLowerCase())) ?? []

  return (
    <div className="page library-page">
      <div className="library-heading"><div><p className="eyebrow">Library</p><h1>Artists</h1><span>{artists.data?.length ?? 0} in your collection</span></div><label className="filter-box"><Search /><input value={filter} onChange={(event) => setFilter(event.target.value)} placeholder="Filter artists" /></label></div>
      {artists.error && <ErrorPanel error={artists.error} retry={() => void artists.refetch()} />}
      {artists.isLoading ? <div className="loading-copy">Opening the artist index...</div> : <div className="media-grid">{visible.map((artist) => <ArtistCard artist={artist} key={artist.id} />)}</div>}
    </div>
  )
}
