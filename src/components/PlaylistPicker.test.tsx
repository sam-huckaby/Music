import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ServerProvider } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import { PlaylistPicker } from './PlaylistPicker'

afterEach(() => { vi.restoreAllMocks(); localStorage.clear() })

describe('playlist picker', () => {
  it('filters editable playlists and allows adding the same song more than once', async () => {
    localStorage.setItem('music-servers-v1', JSON.stringify({ activeId: 'home', profiles: [{ id: 'home', name: 'Home', url: 'https://music.local', username: 'me', password: 'secret' }] }))
    vi.spyOn(subsonic, 'getPlaylists').mockResolvedValue([
      { id: 'owned', name: 'Night Music', songCount: 1, readonly: false },
      { id: 'shared', name: 'Night Shared', songCount: 1, readonly: true },
    ])
    const update = vi.spyOn(subsonic, 'updatePlaylist').mockResolvedValue()
    const close = vi.fn()
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <ServerProvider><PlaylistPicker song={{ id: 'song-1', title: 'Night Song' }} onClose={close} /></ServerProvider>
    </QueryClientProvider>)
    fireEvent.change(screen.getByRole('textbox', { name: 'Find a playlist' }), { target: { value: 'night' } })
    const target = await screen.findByRole('button', { name: /Night Music/ })
    expect(screen.queryByRole('button', { name: /Night Shared/ })).not.toBeInTheDocument()
    fireEvent.click(target)
    await waitFor(() => expect(update).toHaveBeenCalledTimes(1))
    fireEvent.click(target)
    await waitFor(() => expect(update).toHaveBeenCalledTimes(2))
    expect(update).toHaveBeenCalledWith(expect.anything(), 'owned', { songIdToAdd: ['song-1'] })
    expect(close).not.toHaveBeenCalled()
  })
})
