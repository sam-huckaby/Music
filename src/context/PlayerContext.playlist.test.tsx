import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { PlayerProvider, usePlayer } from './PlayerContext'
import { ServerProvider } from './ServerContext'
import { subsonic } from '../lib/subsonic'

afterEach(() => { vi.restoreAllMocks(); localStorage.clear() })

function Controls() {
  const player = usePlayer()
  return <div>
    <button onClick={() => player.playQueue([{ id: 'same', title: 'Same' }, { id: 'same', title: 'Same' }])}>Start</button>
    <button onClick={player.next}>Next</button>
    <span data-testid="position">{player.queueIndex}</span>
  </div>
}

describe('playlist playback', () => {
  it('rewinds audio when consecutive occurrences refer to the same URL', async () => {
    localStorage.setItem('music-servers-v1', JSON.stringify({ activeId: 'home', profiles: [{ id: 'home', name: 'Home', url: 'https://music.local', username: 'me', password: 'secret' }] }))
    const play = vi.spyOn(HTMLMediaElement.prototype, 'play').mockResolvedValue()
    vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => undefined)
    vi.spyOn(HTMLMediaElement.prototype, 'load').mockImplementation(() => undefined)
    vi.spyOn(subsonic, 'scrobble').mockResolvedValue({ status: 'ok', version: '1.16.1' })
    render(<ServerProvider><PlayerProvider><Controls /></PlayerProvider></ServerProvider>)
    fireEvent.click(screen.getByRole('button', { name: 'Start' }))
    await waitFor(() => expect(screen.getByTestId('position')).toHaveTextContent('0'))
    // PlayerProvider owns a detached Audio element; capture it from the play call.
    const played = play.mock.instances[0] as HTMLMediaElement
    await waitFor(() => expect(played.src).toContain('/rest/stream.view'))
    played.currentTime = 37
    fireEvent.click(screen.getByRole('button', { name: 'Next' }))
    await waitFor(() => expect(screen.getByTestId('position')).toHaveTextContent('1'))
    expect(played.currentTime).toBe(0)
  })
})
