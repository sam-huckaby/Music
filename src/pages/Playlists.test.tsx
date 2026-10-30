import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes, useNavigate } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { PlayerProvider } from '../context/PlayerContext'
import { ServerProvider } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import type { PlaylistDetail } from '../types'
import { PlaylistDetailPage, PlaylistEditorPage, PlaylistsPage } from './Playlists'

afterEach(() => { cleanup(); vi.restoreAllMocks(); localStorage.clear() })

function DetailRoute() {
  const navigate = useNavigate()
  return <div>Playlist detail <button type="button" onClick={() => navigate(-1)}>Back to origin</button></div>
}

describe('playlist editor', () => {
  it('automatically creates a playlist, adds duplicate occurrences and removes only one', async () => {
    const scrollTo = vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined)
    localStorage.setItem('music-servers-v1', JSON.stringify({ activeId: 'home', profiles: [{ id: 'home', name: 'Home', url: 'https://music.local', username: 'me', password: 'secret' }] }))
    const song = { id: 'song-1', title: 'Blue Song', artist: 'An Artist' }
    const playlist: PlaylistDetail = { id: 'mix-1', name: 'Blue', songCount: 0, readonly: false, entry: [] }
    const create = vi.spyOn(subsonic, 'createPlaylist').mockImplementation(async (_server, name) => {
      playlist.name = name
      return { ...playlist, entry: [] }
    })
    vi.spyOn(subsonic, 'getPlaylist').mockImplementation(async () => ({ ...playlist, entry: [...(playlist.entry ?? [])] }))
    vi.spyOn(subsonic, 'getPlaylists').mockResolvedValue([])
    vi.spyOn(subsonic, 'searchSongs').mockResolvedValue([song])
    const update = vi.spyOn(subsonic, 'updatePlaylist').mockImplementation(async (_server, _id, changes) => {
      if (changes.name) playlist.name = changes.name
      for (const id of changes.songIdToAdd ?? []) if (id === song.id) playlist.entry!.push(song)
      for (const index of changes.songIndexToRemove ?? []) playlist.entry!.splice(index, 1)
      playlist.songCount = playlist.entry!.length
    })
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <ServerProvider><MemoryRouter initialEntries={['/origin', '/playlists/new']} initialIndex={1}><Routes>
        <Route path="/origin" element={<div>Origin page</div>} />
        <Route path="/playlists/new" element={<PlaylistEditorPage />} />
        <Route path="/playlists/:playlistId/edit" element={<PlaylistEditorPage />} />
        <Route path="/playlists/:playlistId" element={<DetailRoute />} />
      </Routes></MemoryRouter></ServerProvider>
    </QueryClientProvider>)

    expect(scrollTo).toHaveBeenCalledWith(0, 0)
    expect(screen.getByRole('button', { name: 'Back' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Add songs' })).not.toBeInTheDocument()
    expect(screen.getByText('0 songs')).toBeInTheDocument()
    expect(screen.getByText('0 songs').parentElement).toContainElement(screen.getByLabelText('Playlist name'))
    fireEvent.change(screen.getByLabelText('Playlist name'), { target: { value: 'Blue' } })
    expect(screen.getByLabelText('Playlist name')).toHaveValue('Blue')
    expect(screen.queryByText('Blue')).not.toBeInTheDocument()
    fireEvent.blur(screen.getByLabelText('Playlist name'))
    await waitFor(() => expect(create).toHaveBeenCalledWith(expect.anything(), 'Blue'))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Done' })).toBeInTheDocument())
    expect(scrollTo).toHaveBeenCalledTimes(1)
    fireEvent.change(screen.getByLabelText('Search songs to add'), { target: { value: 'Blue' } })
    const add = await screen.findByRole('button', { name: 'Add Blue Song to playlist' })
    fireEvent.click(add)
    await waitFor(() => expect(playlist.entry).toHaveLength(1))
    fireEvent.click(add)
    await waitFor(() => expect(playlist.entry).toHaveLength(2))
    expect(update).toHaveBeenCalledWith(expect.anything(), 'mix-1', { songIdToAdd: ['song-1'] })

    fireEvent.click(screen.getByRole('button', { name: 'Clear song search' }))
    const list = screen.getByRole('list', { name: 'Current playlist' })
    await waitFor(() => expect(within(list).getAllByText('Blue Song')).toHaveLength(2))
    expect(screen.getByText('2 songs')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Remove occurrence 1 of Blue Song' }))
    await waitFor(() => expect(within(list).getAllByText('Blue Song')).toHaveLength(1))
    expect(screen.getByText('1 song')).toBeInTheDocument()
    expect(update).toHaveBeenCalledWith(expect.anything(), 'mix-1', { songIndexToRemove: [0] })
    fireEvent.click(screen.getByRole('button', { name: 'Done' }))
    expect(screen.getByText('Playlist detail')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Back to origin' }))
    expect(screen.getByText('Origin page')).toBeInTheDocument()
  })

  it('returns to the page before an existing playlist after editing', async () => {
    vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined)
    vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => undefined)
    vi.spyOn(HTMLMediaElement.prototype, 'load').mockImplementation(() => undefined)
    localStorage.setItem('music-servers-v1', JSON.stringify({ activeId: 'home', profiles: [{ id: 'home', name: 'Home', url: 'https://music.local', username: 'me', password: 'secret' }] }))
    vi.spyOn(subsonic, 'getPlaylist').mockResolvedValue({ id: 'mix-1', name: 'Blue', songCount: 0, readonly: false, entry: [] })
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <ServerProvider><PlayerProvider><MemoryRouter initialEntries={['/origin', '/playlists/mix-1']} initialIndex={1}><Routes>
        <Route path="/origin" element={<div>Origin page</div>} />
        <Route path="/playlists/:playlistId" element={<PlaylistDetailPage />} />
        <Route path="/playlists/:playlistId/edit" element={<PlaylistEditorPage />} />
      </Routes></MemoryRouter></PlayerProvider></ServerProvider>
    </QueryClientProvider>)
    fireEvent.click(await screen.findByRole('link', { name: 'Edit' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Done' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Back' }))
    expect(screen.getByText('Origin page')).toBeInTheDocument()
  })

  it('confirms deletion, waits for pending saves, and removes the deleted playlist from the library', async () => {
    vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined)
    localStorage.setItem('music-servers-v1', JSON.stringify({ activeId: 'home', profiles: [{ id: 'home', name: 'Home', url: 'https://music.local', username: 'me', password: 'secret' }] }))
    vi.spyOn(subsonic, 'getPlaylist').mockResolvedValue({ id: 'mix-1', name: 'Blue', songCount: 0, readonly: false, entry: [] })
    let playlists = [{ id: 'mix-1', name: 'Blue', songCount: 0, readonly: false }]
    vi.spyOn(subsonic, 'getPlaylists').mockImplementation(async () => [...playlists])
    let finishSave!: () => void
    const update = vi.spyOn(subsonic, 'updatePlaylist').mockImplementation(() => new Promise<void>((resolve) => { finishSave = resolve }))
    const deletion = vi.spyOn(subsonic, 'deletePlaylist').mockImplementation(async () => { playlists = [] })
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <ServerProvider><MemoryRouter initialEntries={['/origin', '/playlists/mix-1/edit']} initialIndex={1}><Routes>
        <Route path="/origin" element={<div>Origin page</div>} />
        <Route path="/playlists/:playlistId/edit" element={<PlaylistEditorPage />} />
        <Route path="/playlists" element={<PlaylistsPage />} />
      </Routes></MemoryRouter></ServerProvider>
    </QueryClientProvider>)

    fireEvent.click(await screen.findByRole('button', { name: 'Delete' }))
    const dialog = screen.getByRole('dialog', { name: 'Delete playlist?' })
    expect(within(dialog).getByText(/Delete “Blue”/)).toBeInTheDocument()
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(deletion).not.toHaveBeenCalled()

    fireEvent.change(screen.getByLabelText('Playlist name'), { target: { value: 'Blue Updated' } })
    fireEvent.blur(screen.getByLabelText('Playlist name'))
    await waitFor(() => expect(update).toHaveBeenCalledOnce())
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    fireEvent.click(screen.getByRole('button', { name: 'Delete playlist' }))
    expect(deletion).not.toHaveBeenCalled()
    finishSave()
    await waitFor(() => expect(deletion).toHaveBeenCalledWith(expect.anything(), 'mix-1'))
    expect(await screen.findByRole('heading', { name: 'Playlists' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Blue/ })).not.toBeInTheDocument()
  })

  it('keeps the confirmation open and displays a server error when deletion fails', async () => {
    vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined)
    localStorage.setItem('music-servers-v1', JSON.stringify({ activeId: 'home', profiles: [{ id: 'home', name: 'Home', url: 'https://music.local', username: 'me', password: 'secret' }] }))
    vi.spyOn(subsonic, 'getPlaylist').mockResolvedValue({ id: 'mix-1', name: 'Blue', songCount: 0, readonly: false, entry: [] })
    const deletion = vi.spyOn(subsonic, 'deletePlaylist').mockRejectedValueOnce(new Error('Server unavailable')).mockResolvedValueOnce()
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <ServerProvider><MemoryRouter initialEntries={['/playlists/mix-1/edit']}><Routes>
        <Route path="/playlists/:playlistId/edit" element={<PlaylistEditorPage />} />
        <Route path="/playlists" element={<div>Playlists library</div>} />
      </Routes></MemoryRouter></ServerProvider>
    </QueryClientProvider>)
    fireEvent.click(await screen.findByRole('button', { name: 'Delete' }))
    fireEvent.click(screen.getByRole('button', { name: 'Delete playlist' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Server unavailable')
    expect(screen.getByRole('dialog', { name: 'Delete playlist?' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Delete playlist' }))
    await waitFor(() => expect(deletion).toHaveBeenCalledTimes(2))
    expect(screen.getByText('Playlists library')).toBeInTheDocument()
  })
})
