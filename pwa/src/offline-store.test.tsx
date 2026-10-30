import 'fake-indexeddb/auto'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { OfflineProvider, musicSource, useOffline } from './offline'
import type { ServerProfile, Song } from '../../src/types'

const server: ServerProfile = { id: 'offline-test', name: 'Home', url: location.origin, username: 'listener', password: 'not-in-cache' }
const song: Song = { id: 'offline-song', title: 'A Song', albumId: 'record' }

function Probe() {
  const offline = useOffline()
  return <>
    <output data-testid="state">{offline.state(server, song) ?? 'none'}</output>
    <button type="button" onClick={() => void offline.saveSong(server, song)}>Save</button>
    <button type="button" onClick={() => void offline.removeSong(server, song)}>Remove</button>
  </>
}

afterEach(() => { cleanup(); vi.restoreAllMocks(); vi.unstubAllGlobals() })

describe('PWA download store', () => {
  it('saves MP3 audio, restores download metadata on reload and removes it again', async () => {
    const files = new Map<string, Response>()
    vi.stubGlobal('caches', { open: async () => ({
      match: async (key: string) => files.get(key)?.clone(),
      put: async (key: string, response: Response) => { files.set(key, response.clone()) },
      delete: async (key: string) => files.delete(key),
      keys: async () => [...files.keys()].map((key) => new Request(new URL(key, location.origin))),
    }) })
    Object.defineProperty(navigator, 'serviceWorker', { configurable: true, value: { controller: {} } })
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(new Uint8Array([1, 2, 3]), { status: 200 }))

    render(<OfflineProvider><Probe /></OfflineProvider>)
    fireEvent.click(await screen.findByRole('button', { name: 'Save' }))
    await waitFor(() => expect(screen.getByTestId('state')).toHaveTextContent('saved'))
    expect(String(fetchMock.mock.calls[0][0])).toContain('format=mp3')
    expect([...files.keys()][0]).not.toContain(server.password)
    expect(musicSource(server, song)).toContain('/offline-media/')

    cleanup()
    render(<OfflineProvider><Probe /></OfflineProvider>)
    await waitFor(() => expect(screen.getByTestId('state')).toHaveTextContent('saved'))
    fireEvent.click(screen.getByRole('button', { name: 'Remove' }))
    await waitFor(() => expect(screen.getByTestId('state')).toHaveTextContent('none'))
    expect(files.size).toBe(0)
    expect(musicSource(server, song)).toContain('/rest/stream.view')
  })
})
