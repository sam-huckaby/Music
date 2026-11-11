import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ServerProvider } from '../../src/context/ServerContext'
import { subsonic } from '../../src/lib/subsonic'
import type { PlaylistDetail, ServerProfile } from '../../src/types'
import { PwaPlaylistDetailPage, PwaPlaylistEditorPage, PwaPlaylistsPage } from './playlists'
import { PwaSongList } from './PwaSongList'

const fixture = vi.hoisted(() => ({
  offline: true,
  connected: false,
  playQueue: vi.fn(),
  cachePlaylist: vi.fn(),
  playlists: vi.fn(),
  playlist: vi.fn(),
  state: vi.fn(),
}))

vi.mock('./offline', () => ({ useOffline: () => fixture, serverKey: () => 'test-server' }))
vi.mock('../../src/context/PlayerContext', () => ({
  useQueuePlayer: () => ({ playQueue: fixture.playQueue, addToQueue: vi.fn(), current: null, playing: false, queueFull: false }),
}))

const server: ServerProfile = { id: 'pwa-playlist-test', name: 'Home', url: 'https://music.local', username: 'listener', password: 'secret' }
const repeat = { id: 'repeat', title: 'Repeat', artist: 'Artist' }
const missing = { id: 'missing', title: 'Not downloaded', artist: 'Artist' }
const playlist: PlaylistDetail = { id: 'mix', name: 'Night Mix', songCount: 3, readonly: false, entry: [repeat, missing, repeat] }

function mount(path: string) {
  localStorage.setItem('music-servers-v1', JSON.stringify({ profiles: [server], activeId: server.id }))
  return render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <ServerProvider><MemoryRouter initialEntries={[path]}><Routes>
      <Route path="/playlists" element={<PwaPlaylistsPage />} />
      <Route path="/playlists/new" element={<PwaPlaylistEditorPage />} />
      <Route path="/playlists/:playlistId/edit" element={<PwaPlaylistEditorPage />} />
      <Route path="/playlists/:playlistId" element={<PwaPlaylistDetailPage />} />
    </Routes></MemoryRouter></ServerProvider>
  </QueryClientProvider>)
}

afterEach(() => {
  cleanup()
  localStorage.clear()
  vi.restoreAllMocks()
  fixture.playQueue.mockReset()
  fixture.cachePlaylist.mockReset()
  fixture.playlists.mockReset()
  fixture.playlist.mockReset()
  fixture.state.mockReset()
  fixture.offline = true
  fixture.connected = false
})

beforeEach(() => {
  vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined)
})

describe('PWA playlists', () => {
  it('plays only downloaded occurrences in their original order without enabling editing', () => {
    fixture.playlists.mockReturnValue([playlist])
    fixture.playlist.mockReturnValue(playlist)
    fixture.state.mockImplementation((_server: ServerProfile, song: { id: string }) => song.id === 'repeat' ? 'saved' : undefined)
    const fetch = vi.spyOn(subsonic, 'getPlaylist')
    mount('/playlists/mix')

    const songs = screen.getByRole('list', { name: 'Night Mix downloaded songs' })
    expect(within(songs).getAllByText('Repeat')).toHaveLength(2)
    expect(within(songs).queryByText('Not downloaded')).not.toBeInTheDocument()
    expect(screen.getByText('3 songs · 2 downloaded · 0:00')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Edit' })).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Play playlist' }))
    expect(fixture.playQueue).toHaveBeenCalledWith([repeat, repeat])
    fireEvent.click(screen.getAllByLabelText('Options for Repeat')[0])
    expect(screen.getAllByRole('button', { name: 'Add to playlist' })[0]).toBeDisabled()
    expect(fetch).not.toHaveBeenCalled()
  })

  it('shows cached playlists without an active create link and redirects offline editing', () => {
    fixture.playlists.mockReturnValue([playlist])
    fixture.playlist.mockReturnValue(playlist)
    mount('/playlists/new')
    expect(screen.getByRole('heading', { name: 'Playlists' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Night Mix/ })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Create playlist' })).not.toBeInTheDocument()
  })

  it('falls back to a cached read-only detail when the server cannot be reached', async () => {
    fixture.offline = false
    fixture.connected = true
    fixture.playlists.mockReturnValue([playlist])
    fixture.playlist.mockReturnValue(playlist)
    fixture.state.mockReturnValue('saved')
    vi.spyOn(subsonic, 'getPlaylists').mockRejectedValue(new Error('Server unavailable'))
    vi.spyOn(subsonic, 'getPlaylist').mockRejectedValue(new Error('Server unavailable'))
    mount('/playlists/mix')

    await waitFor(() => expect(screen.getByText('Offline playlist')).toBeInTheDocument())
    expect(screen.queryByRole('link', { name: 'Edit' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Play playlist' })).toBeEnabled()
  })

  it('shows the editable online detail and plays every ordered occurrence', async () => {
    fixture.offline = false
    fixture.connected = true
    fixture.playlists.mockReturnValue([])
    fixture.state.mockReturnValue(undefined)
    vi.spyOn(subsonic, 'getPlaylists').mockResolvedValue([playlist])
    vi.spyOn(subsonic, 'getPlaylist').mockResolvedValue(playlist)
    mount('/playlists/mix')

    expect(await screen.findByRole('link', { name: 'Edit' })).toBeInTheDocument()
    const songs = screen.getByRole('list', { name: 'Night Mix track list' })
    expect(within(songs).getAllByText('Repeat')).toHaveLength(2)
    expect(within(songs).getByText('Not downloaded')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Play playlist' }))
    expect(fixture.playQueue).toHaveBeenCalledWith([repeat, missing, repeat])
    fireEvent.click(screen.getAllByLabelText('Options for Repeat')[0])
    expect(screen.getAllByRole('button', { name: 'Add to playlist' })[0]).toBeEnabled()
  })

  it('opens the playlist picker from a PWA song menu online and disables the action offline', async () => {
    fixture.offline = false
    fixture.connected = true
    fixture.state.mockReturnValue(undefined)
    fixture.playlists.mockReturnValue([])
    vi.spyOn(subsonic, 'getPlaylists').mockResolvedValue([playlist])
    const update = vi.spyOn(subsonic, 'updatePlaylist').mockResolvedValue()
    localStorage.setItem('music-servers-v1', JSON.stringify({ profiles: [server], activeId: server.id }))
    const renderList = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ServerProvider><MemoryRouter><PwaSongList songs={[repeat]} album={null} /></MemoryRouter></ServerProvider></QueryClientProvider>)
    renderList()
    fireEvent.click(screen.getByLabelText('Options for Repeat'))
    fireEvent.click(await screen.findByRole('button', { name: 'Add to playlist' }))
    const picker = await screen.findByRole('dialog', { name: 'Add Repeat to playlist' })
    fireEvent.click(within(picker).getByRole('button', { name: /Night Mix/ }))
    await waitFor(() => expect(update).toHaveBeenCalledWith(server, playlist.id, { songIdToAdd: [repeat.id] }))

    cleanup()
    fixture.offline = true
    fixture.connected = false
    renderList()
    fireEvent.click(screen.getByLabelText('Options for Repeat'))
    expect(screen.getByRole('button', { name: 'Add to playlist' })).toBeDisabled()
  })
})
