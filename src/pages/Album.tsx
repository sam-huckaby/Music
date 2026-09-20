import { useQuery } from '@tanstack/react-query'
import { ChevronLeft, Play } from 'lucide-react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { Artwork } from '../components/Artwork'
import { formatTime, SongList } from '../components/Media'
import { useQueuePlayer } from '../context/PlayerContext'
import { useServers } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import { ErrorPanel } from './Home'

export function AlbumPage() {
  const { albumId = '' } = useParams()
  const navigate = useNavigate()
  const { activeServer } = useServers()
  const { playQueue } = useQueuePlayer()
  const album = useQuery({ queryKey: ['album', activeServer!.id, albumId], queryFn: ({ signal }) => subsonic.album(activeServer!, albumId, signal) })

  if (album.error) return <div className="page"><ErrorPanel error={album.error} retry={() => void album.refetch()} /></div>
  if (!album.data) return <div className="loading-copy page">Taking this album off the shelf...</div>
  const songs = album.data.song ?? []
  return (
    <div className="page detail-page">
      <header className="album-hero">
        <div className="album-art-column">
          <button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button>
          <Artwork coverArt={album.data.coverArt ?? album.data.id} alt={`${album.data.name} cover`} size={512} />
        </div>
        <div><p className="eyebrow">Album</p><h1>{album.data.name}</h1>{album.data.artistId ? <Link className="artist-link" to={`/artists/${album.data.artistId}`}>{album.data.artist}</Link> : <p>{album.data.artist}</p>}<p className="album-meta">{[album.data.year, album.data.genre, `${songs.length} songs`, formatTime(album.data.duration ?? 0)].filter(Boolean).join(' · ')}</p><button className="button play-album" type="button" onClick={() => playQueue(songs)}><Play fill="currentColor" /> Play album</button></div>
      </header>
      <SongList songs={songs} label={`${album.data.name} track list`} />
    </div>
  )
}
