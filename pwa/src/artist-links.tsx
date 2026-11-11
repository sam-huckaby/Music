import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link, Navigate, useParams } from 'react-router-dom'
import { ArtistHrefContext } from '../../src/context/ArtistHrefContext'
import { useServers } from '../../src/context/ServerContext'
import { subsonic } from '../../src/lib/subsonic'
import { useOffline } from './offline'

export function PwaArtistLinks({ children }: { children: ReactNode }) {
  const server = useServers().activeServer
  const { offline, connected, albums } = useOffline()
  const saved = server ? albums(server) : []
  const href = (name: string, id?: string) => {
    if (server && (offline || !connected)) {
      const matching = saved.filter((album) => album.artist === name && (!id || album.artistId === id))
      const ids = [...new Set(matching.map((album) => album.artistId ?? `name:${name}`))]
      if (ids.length === 1) return `/downloads/artists/${encodeURIComponent(ids[0])}`
    }
    return id && !offline && connected
      ? `/artists/${encodeURIComponent(id)}`
      : `/artists/resolve/${encodeURIComponent(name)}`
  }
  return <ArtistHrefContext.Provider value={href}>{children}</ArtistHrefContext.Provider>
}

export function ResolveArtist() {
  const { artistName = '' } = useParams()
  const server = useServers().activeServer!
  const { offline, connected, albums } = useOffline()
  const saved = albums(server)
  const artists = useQuery({
    queryKey: ['artists', server.id],
    queryFn: ({ signal }) => subsonic.artists(server, signal),
    enabled: !offline && connected,
  })
  const matches = (offline || !connected
    ? saved.map((album) => ({ id: album.artistId ?? `name:${album.artist}`, name: album.artist }))
    : artists.data ?? []).filter((artist) => artist.name?.trim().toLocaleLowerCase() === artistName.trim().toLocaleLowerCase())
  const unique = [...new Map(matches.map((artist) => [artist.id, artist])).values()]
  const prefix = offline || !connected ? '/downloads/artists/' : '/artists/'
  if (unique.length === 1) return <Navigate to={`${prefix}${encodeURIComponent(unique[0].id)}`} replace />
  return <div className="page"><h1>{artistName}</h1>
    {artists.isLoading && !offline && connected && <p>Finding this artist...</p>}
    {unique.length > 1 && <div className="media-grid">{unique.map((artist) =>
      <Link key={artist.id} to={`${prefix}${encodeURIComponent(artist.id)}`}>{artist.name}</Link>)}</div>}
    {!unique.length && !artists.isLoading && <p>{offline || !connected
      ? 'This artist is not available in your downloads.' : 'No matching artist in this library.'}</p>}
    {!unique.length && !offline && connected && <Link to={`/search?artist=${encodeURIComponent(artistName)}`}>Search for {artistName}</Link>}
  </div>
}
