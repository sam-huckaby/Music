import 'fake-indexeddb/auto'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ServerProvider } from '../../src/context/ServerContext'
import { useServers } from '../../src/context/ServerContext'
import { subsonic } from '../../src/lib/subsonic'
import { useOffline, OfflineProvider } from './offline'
import { PlaylistSync } from './playlists'

function Probe() {
  const server = useServers().activeServer!
  const offline = useOffline()
  return <>
    <output data-testid="playlists">{offline.playlists(server).map((playlist) => playlist.name).join(',')}</output>
    <output data-testid="entries">{offline.playlist(server, 'saved-mix')?.entry?.map((song) => song.id).join(',') ?? 'uncached'}</output>
    <button type="button" onClick={() => offline.setOffline(true)}>Downloaded music only</button>
  </>
}

afterEach(() => { cleanup(); localStorage.clear(); vi.restoreAllMocks(); vi.unstubAllGlobals() })

describe('PWA playlist synchronization', () => {
  it('caches full playlist order and restores it after a provider reload in offline mode', async () => {
    vi.stubGlobal('caches', { open: async () => ({ match: async () => undefined }) })
    localStorage.setItem('music-servers-v1', JSON.stringify({ profiles: [{ id: 'playlist-sync-test', name: 'Home', url: 'https://music.local', username: 'sync-test', password: 'secret' }], activeId: 'playlist-sync-test' }))
    const list = vi.spyOn(subsonic, 'getPlaylists').mockResolvedValue([{ id: 'saved-mix', name: 'An Offline Mix', songCount: 2, readonly: false }])
    const detail = vi.spyOn(subsonic, 'getPlaylist').mockResolvedValue({ id: 'saved-mix', name: 'An Offline Mix', songCount: 2, readonly: false, entry: [{ id: 'same', title: 'Same' }, { id: 'same', title: 'Same' }] })
    const mount = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <ServerProvider><OfflineProvider><PlaylistSync /><Probe /></OfflineProvider></ServerProvider>
    </QueryClientProvider>)

    mount()
    await waitFor(() => expect(screen.getByTestId('entries')).toHaveTextContent('same,same'))
    expect(screen.getByTestId('playlists')).toHaveTextContent('An Offline Mix')
    fireEvent.click(screen.getByRole('button', { name: 'Downloaded music only' }))
    const fetched = list.mock.calls.length
    const detailsFetched = detail.mock.calls.length
    cleanup()
    vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(false)
    mount()
    await waitFor(() => expect(screen.getByTestId('entries')).toHaveTextContent('same,same'))
    expect(list).toHaveBeenCalledTimes(fetched)
    expect(detail).toHaveBeenCalledTimes(detailsFetched)
  })
})
