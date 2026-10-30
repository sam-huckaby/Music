import { useQuery } from '@tanstack/react-query'
import { useServers } from '../../src/context/ServerContext'
import { subsonic } from '../../src/lib/subsonic'
import { useOffline } from './offline'

export function usePlaylistMode() {
  const server = useServers().activeServer!
  const offline = useOffline()
  const list = useQuery({
    queryKey: ['playlists', server.id],
    queryFn: ({ signal }) => subsonic.getPlaylists(server, signal),
    enabled: !offline.offline && offline.connected,
    notifyOnChangeProps: 'all',
  })
  return { server, offline, list, cached: offline.playlists(server), readOnly: offline.offline || !offline.connected || Boolean(list.error) }
}
