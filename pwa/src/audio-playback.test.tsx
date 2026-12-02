import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PlayerProvider, usePlayer } from '../../src/context/PlayerContext'
import { ServerProvider } from '../../src/context/ServerContext'
import { subsonic } from '../../src/lib/subsonic'
import type { ServerProfile, Song } from '../../src/types'
import { AudioBuffer } from './audio-buffer'

vi.mock('./offline', () => ({
  musicSource: (_server: ServerProfile, song: Song, format?: string) =>
    `https://music.test/${song.id}?format=${format ?? 'original'}`,
}))

const songs = Array.from({ length: 5 }, (_, i) => ({ id: String(i), title: `Song ${i}` }))

function Controls() {
  const player = usePlayer()
  return <>
    <button onClick={() => player.playQueue(songs)}>Start</button>
    <button onClick={player.next}>Next</button>
    <button onClick={player.previous}>Back</button>
    <button onClick={player.clear}>Clear</button>
    <span data-testid="song">{player.current?.id}</span>
  </>
}

beforeEach(() => {
  localStorage.setItem('music-servers-v1', JSON.stringify({
    activeId: 'home', profiles: [{
      id: 'home', name: 'Home', url: 'https://music.test', username: 'u', password: 'p',
    }],
  }))
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockResolvedValue()
  vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => {})
  vi.spyOn(HTMLMediaElement.prototype, 'load').mockImplementation(() => {})
  vi.spyOn(subsonic, 'scrobble').mockResolvedValue({ status: 'ok', version: '1.16.1' })
  vi.stubGlobal('fetch', vi.fn().mockImplementation(async () => new Response('complete audio')))
  let id = 0
  vi.spyOn(URL, 'createObjectURL').mockImplementation(() => `blob:audio-${id++}`)
  vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
})
afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  localStorage.clear()
})

function mount() {
  const buffer = new AudioBuffer()
  const view = render(<ServerProvider>
    <PlayerProvider sourceUrl={buffer.sourceUrl} audioBuffer={buffer} mediaSessionControls>
      <Controls />
    </PlayerProvider>
  </ServerProvider>)
  fireEvent.click(screen.getByText('Start'))
  const audio = vi.mocked(HTMLMediaElement.prototype.play).mock.instances[0] as HTMLAudioElement
  return { ...view, buffer, audio }
}

describe('buffered PWA playback integration', () => {
  it('starts streaming immediately without replacing the live source when preloading completes', async () => {
    const { audio } = mount()
    expect(audio.src).toBe('https://music.test/0?format=original')
    await waitFor(() => expect(URL.createObjectURL).toHaveBeenCalledTimes(2))
    expect(audio.src).toBe('https://music.test/0?format=original')
    expect(fetch).toHaveBeenCalledTimes(2)
  })

  it('uses local audio on automatic advance and Back, preloading the earlier neighbor', async () => {
    const { audio } = mount()
    await waitFor(() => expect(URL.createObjectURL).toHaveBeenCalledTimes(2))
    fireEvent.ended(audio)
    await waitFor(() => expect(screen.getByTestId('song')).toHaveTextContent('1'))
    expect(audio.src).toMatch(/^blob:/)
    await waitFor(() => expect(URL.createObjectURL).toHaveBeenCalledTimes(3))
    fireEvent.click(screen.getByText('Next'))
    await waitFor(() => expect(URL.createObjectURL).toHaveBeenCalledTimes(4))
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:audio-0')
    fireEvent.click(screen.getByText('Back'))
    expect(audio.src).toBe('blob:audio-1')
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(5))
    expect(fetch).toHaveBeenLastCalledWith('https://music.test/0?format=mp3', expect.anything())
  })

  it('streams immediately after rapid uncached skips and releases everything on clear and unmount', async () => {
    const { audio, unmount } = mount()
    // These advances occur before the asynchronous body downloads can complete.
    fireEvent.click(screen.getByText('Next'))
    fireEvent.click(screen.getByText('Next'))
    expect(audio.src).toBe('https://music.test/2?format=original')
    await waitFor(() => expect(URL.createObjectURL).toHaveBeenCalledTimes(3))
    fireEvent.click(screen.getByText('Clear'))
    expect(audio.getAttribute('src')).toBeNull()
    expect(URL.revokeObjectURL).toHaveBeenCalledTimes(3)
    fireEvent.click(screen.getByText('Start'))
    await waitFor(() => expect(URL.createObjectURL).toHaveBeenCalledTimes(5))
    unmount()
    expect(URL.revokeObjectURL).toHaveBeenCalledTimes(5)
  })

  it('plays the prefetched next song and retained previous song after signal is lost', async () => {
    const { audio } = mount()
    await waitFor(() => expect(URL.createObjectURL).toHaveBeenCalledTimes(2))
    vi.mocked(fetch).mockRejectedValue(new TypeError('Network disconnected'))
    fireEvent.ended(audio)
    await waitFor(() => expect(screen.getByTestId('song')).toHaveTextContent('1'))
    expect(audio.src).toBe('blob:audio-1')
    fireEvent.click(screen.getByText('Back'))
    expect(audio.src).toBe('blob:audio-0')
    expect(URL.revokeObjectURL).not.toHaveBeenCalledWith('blob:audio-0')
  })
})
