import { useQuery } from '@tanstack/react-query'
import { GenreCard } from '../components/Media'
import { useServers } from '../context/ServerContext'
import { sortGenres } from '../lib/genres'
import { subsonic } from '../lib/subsonic'
import { ErrorPanel } from './Home'

export function GenresPage() {
  const { activeServer } = useServers()
  const genres = useQuery({
    queryKey: ['genres', activeServer!.id],
    queryFn: ({ signal }) => subsonic.getGenres(activeServer!, signal),
  })
  const sorted = sortGenres(genres.data ?? [])

  return (
    <div className="page library-page">
      <div className="library-heading"><div><p className="eyebrow">Library</p><h1>Genres</h1><span>{sorted.length} in your collection</span></div></div>
      {genres.error && <ErrorPanel error={genres.error} retry={() => void genres.refetch()} />}
      {genres.isLoading
        ? <div className="loading-copy">Opening the genre index...</div>
        : <div className="media-grid genre-grid">{sorted.map((genre) => <GenreCard genre={genre} key={genre.value} />)}</div>}
    </div>
  )
}
