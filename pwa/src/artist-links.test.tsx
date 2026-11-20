import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { MemoryRouter, Route, Routes, useParams } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AlbumCard, SongList } from '../../src/components/Media'
import { ServerProvider } from '../../src/context/ServerContext'
import { PreferencesProvider } from '../../src/context/PreferencesContext'
import { subsonic } from '../../src/lib/subsonic'
import type { AlbumDetail, ServerProfile, Song } from '../../src/types'
import { PwaArtistLinks, ResolveArtist } from './artist-links'
import { PwaSongList } from './PwaSongList'

const fixture = vi.hoisted(() => ({
  offline: false, connected: true, albums: vi.fn<() => AlbumDetail[]>(() => []), playlists: vi.fn(() => []),
  playQueue: vi.fn(), state: vi.fn(),
}))
vi.mock('./offline', () => ({ useOffline: () => fixture }))
vi.mock('../../src/context/PlayerContext', () => ({
  useQueuePlayer: () => ({ playQueue: fixture.playQueue, addToQueue: vi.fn(), current: null, playing: false, queueFull: false }),
}))

const server: ServerProfile = { id: 'server', name: 'Home', url: 'https://music.example', username: 'user', password: 'secret' }
const song: Song = { id: 'song', title: 'The song', artist: 'The band', artistId: 'band-id', albumId: 'album' }

function Destination() {
  const { artistId } = useParams()
  return <p>Band page {artistId}</p>
}

function mount(content: ReactNode) {
  localStorage.setItem('music-servers-v1', JSON.stringify({ profiles: [server], activeId: server.id }))
  return render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <PreferencesProvider><ServerProvider><PwaArtistLinks><MemoryRouter initialEntries={['/']}><Routes>
      <Route path="/" element={content} />
      <Route path="/artists/resolve/:artistName" element={<ResolveArtist />} />
      <Route path="/artists/:artistId" element={<Destination />} />
      <Route path="/downloads/artists/:artistId" element={<Destination />} />
    </Routes></MemoryRouter></PwaArtistLinks></ServerProvider></PreferencesProvider>
  </QueryClientProvider>)
}

afterEach(() => {
  cleanup()
  localStorage.clear()
  vi.restoreAllMocks()
  fixture.offline = false
  fixture.connected = true
  fixture.albums.mockReset().mockReturnValue([])
  fixture.playQueue.mockReset()
  fixture.state.mockReset()
})

describe('PWA artist navigation', () => {
  it('plays a song when its artist is tapped and keeps its menu separate', () => {
    fixture.offline = true
    fixture.connected = false
    fixture.albums.mockReturnValue([{ id: 'album', name: 'Album', artist: 'The band', artistId: 'band-id' }])
    mount(<PwaSongList songs={[song]} album={null} />)
    expect(screen.queryByRole('link', { name: 'The band' })).not.toBeInTheDocument()
    fireEvent.click(screen.getByText('The band'))
    expect(fixture.playQueue).toHaveBeenCalledWith([song], 0)
    fixture.playQueue.mockClear()
    fireEvent.click(screen.getByLabelText('Options for The song'))
    expect(fixture.playQueue).not.toHaveBeenCalled()
  })

  it('uses the whole shared search-song tile for playback, with a separate options menu', () => {
    mount(<SongList songs={[song]} />)
    expect(screen.queryByRole('link', { name: 'The band' })).not.toBeInTheDocument()
    fireEvent.click(screen.getByText('The band'))
    expect(fixture.playQueue).toHaveBeenCalledWith([song], 0)
    fixture.playQueue.mockClear()
    fireEvent.click(screen.getByText('0:00'))
    expect(fixture.playQueue).toHaveBeenCalledWith([song], 0)
    fixture.playQueue.mockClear()
    fireEvent.click(screen.getByRole('button', { name: 'More options for The song' }))
    expect(fixture.playQueue).not.toHaveBeenCalled()
  })

  it('keeps album and band destinations independent', () => {
    mount(<AlbumCard album={{ id: 'album', name: 'Album', artist: 'The band', artistId: 'band-id' }} />)
    expect(screen.getByRole('link', { name: 'The band' })).toHaveAttribute('href', '/artists/band-id')
    expect(screen.getByRole('link', { name: /Album/ })).toHaveAttribute('href', '/albums/album')
  })

  it('resolves a name-only artist to its actual ID', async () => {
    vi.spyOn(subsonic, 'artists').mockResolvedValue([{ id: 'band-id', name: 'The band' }])
    mount(<AlbumCard album={{ id: 'album', name: 'Album', artist: 'The band' }} />)
    fireEvent.click(screen.getByRole('link', { name: 'The band' }))
    await waitFor(() => expect(screen.getByText('Band page band-id')).toBeInTheDocument())
  })
})
