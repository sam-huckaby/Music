import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AudiobookPage } from './Audiobook'
import { BookDetail, BookProvider } from '../../pwa/src/books'
import { subsonic } from '../lib/subsonic'
import type { AlbumDetail } from '../types'

vi.mock('../context/PlayerContext', () => ({ usePlayer: () => ({ clear: vi.fn() }) }))
const fixture = vi.hoisted(() => ({
  server: { id: 's', name: 'S', url: 'https://music.test', username: 'u', password: 'p' },
}))
vi.mock('../context/ServerContext', () => ({
  useServers: () => ({ activeServer: fixture.server }),
}))
vi.mock('../components/Artwork', () => ({ Artwork: () => null }))

const book: AlbumDetail = {
  id: 'book', name: 'Book', song: [
    { id: 'file', title: 'Whole book file', duration: 600 },
    { id: 'file2', title: 'Separate chapter', duration: 60 },
  ],
  embeddedChapter: [
    { id: 'one', trackId: 'file', title: 'Opening', startMs: 0, endMs: 120000 },
    { id: 'two', trackId: 'file', title: 'Middle', startMs: 120000, endMs: 300000 },
    { id: 'three', trackId: 'file', title: 'Ending', startMs: 300000, endMs: 600000 },
  ],
}
let audio: HTMLAudioElement
let client: QueryClient

beforeEach(() => {
  vi.stubGlobal('Audio', function () {
    audio = document.createElement('audio')
    Object.defineProperty(audio, 'duration', { configurable: true, value: 600 })
    return audio
  })
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockResolvedValue()
  vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => {})
  vi.spyOn(HTMLMediaElement.prototype, 'load').mockImplementation(() => {})
  vi.spyOn(subsonic, 'getAudiobook').mockResolvedValue(book)
  vi.spyOn(subsonic, 'getAudiobookProgress').mockResolvedValue({
    albumId: 'book', trackId: 'file', positionMs: 150000, completed: false,
  })
  vi.spyOn(subsonic, 'saveAudiobookProgress').mockResolvedValue({ status: 'ok', version: '1.16.1' })
})
afterEach(() => { cleanup(); vi.restoreAllMocks(); vi.unstubAllGlobals() })

describe.each(['web', 'PWA'])('%s audiobook chapter interface', (platform) => {
  async function mount() {
    client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(<QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/audiobooks/book']}><Routes>
        <Route path="/audiobooks/:bookId" element={platform === 'web' ? <AudiobookPage /> : <BookProvider><BookDetail /></BookProvider>} />
      </Routes></MemoryRouter>
    </QueryClientProvider>)
    if (platform === 'PWA') fireEvent.click(await screen.findByRole('button', { name: 'Resume book' }))
    const slider = await screen.findByRole('slider', { name: 'Chapter position' })
    fireEvent.loadedMetadata(audio)
    return slider
  }

  it('resumes with chapter-relative progress and seeks to the chapter beginning, middle, and end', async () => {
    const slider = await mount()
    expect(slider).toHaveAttribute('min', '0')
    expect(slider).toHaveAttribute('max', '180')
    expect(slider).toHaveValue('30')
    const controls = screen.getByRole('region', { name: 'Audiobook player' })
    expect(within(controls).getByText('0:30')).toBeInTheDocument()
    expect(within(controls).getByText('3:00')).toBeInTheDocument()
    expect(screen.getByRole('button', { current: true })).toHaveTextContent('Middle')
    expect(screen.getByRole('button', { current: true }).closest('li')).toHaveClass('is-playing')
    fireEvent.change(slider, { target: { value: '0' } })
    expect(audio.currentTime).toBe(120)
    fireEvent.change(slider, { target: { value: '90' } })
    expect(audio.currentTime).toBe(210)
    expect(subsonic.saveAudiobookProgress).toHaveBeenLastCalledWith(expect.anything(), 'book', 'file', 210000, false)
    fireEvent.change(slider, { target: { value: '180' } })
    expect(audio.currentTime).toBe(300)
    expect(screen.getByRole('button', { current: true })).toHaveTextContent('Ending')
    expect(slider).toHaveValue('0')
    expect(slider).toHaveAttribute('max', '300')
  })

  it('shows the shared clock above a single-line book title', async () => {
    await mount()
    const title = screen.getByRole('heading', { level: 1, name: book.name })
    expect(title).toHaveClass('now-title')
    expect(title).toHaveAttribute('title', book.name)
    const clock = document.querySelector('time.audiobook-clock')!
    expect(clock).toBeInTheDocument()
    expect(clock).toHaveAttribute('datetime')
    expect(clock.textContent).toMatch(/\d{1,2}:\d{2}/)
    expect(clock.compareDocumentPosition(title) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  it('moves the indicator on natural chapter transitions and keeps it while paused', async () => {
    const slider = await mount()
    audio.currentTime = 305
    fireEvent.timeUpdate(audio)
    expect(screen.getByRole('button', { current: true })).toHaveTextContent('Ending')
    expect(slider).toHaveValue('5')
    fireEvent.pause(audio)
    expect(screen.getAllByRole('button', { current: true })).toHaveLength(1)
    expect(screen.getByRole('button', { current: true })).toHaveTextContent('Ending')
    fireEvent.click(screen.getByRole('button', { name: /1Opening/ }))
    expect(audio.currentTime).toBe(0)
    expect(slider).toHaveAttribute('max', '120')
  })

  it('handles a separate chapter file without applying the previous embedded offset', async () => {
    const slider = await mount()
    fireEvent.ended(audio)
    Object.defineProperty(audio, 'duration', { configurable: true, value: 60 })
    fireEvent.loadedMetadata(audio)
    fireEvent.durationChange(audio)
    await waitFor(() => expect(screen.getByRole('button', { current: true })).toHaveTextContent('Separate chapter'))
    expect(slider).toHaveAttribute('max', '60')
    expect(slider).toHaveValue('0')
    fireEvent.change(slider, { target: { value: '30' } })
    expect(audio.currentTime).toBe(30)
    expect(subsonic.saveAudiobookProgress).toHaveBeenLastCalledWith(expect.anything(), 'book', 'file2', 30000, false)
  })

  it('preserves ten/thirty-second skips, including crossing chapter boundaries', async () => {
    const slider = await mount()
    fireEvent.click(screen.getByRole('button', { name: 'Back 10 seconds' }))
    expect(audio.currentTime).toBe(140)
    expect(slider).toHaveValue('20')
    audio.currentTime = 295
    fireEvent.timeUpdate(audio)
    fireEvent.click(screen.getByRole('button', { name: 'Forward 30 seconds' }))
    expect(audio.currentTime).toBe(325)
    expect(slider).toHaveValue('25')
    expect(screen.getByRole('button', { current: true })).toHaveTextContent('Ending')
  })

  it('invalidates the recently played shelf after a successful progress save', async () => {
    const slider = await mount()
    const key = ['audiobooks', 's', 'recent']
    client.setQueryData(key, [])
    expect(client.getQueryState(key)?.isInvalidated).toBe(false)
    fireEvent.change(slider, { target: { value: '90' } })
    await waitFor(() => expect(client.getQueryState(key)?.isInvalidated).toBe(true))
  })
})
