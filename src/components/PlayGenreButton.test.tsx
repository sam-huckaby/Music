import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PlayGenreButton } from './PlayGenreButton'
import type { Song } from '../types'

const fixture = vi.hoisted(() => ({ playGenre: vi.fn() }))
vi.mock('../context/PlayerContext', () => ({ useQueuePlayer: () => fixture }))
beforeEach(() => fixture.playGenre.mockReset())
afterEach(cleanup)

describe('Play genre button', () => {
  it('prevents duplicate requests while loading and starts the full genre', async () => {
    let complete!: (songs: Song[]) => void
    const load = vi.fn(() => new Promise<Song[]>((resolve) => { complete = resolve }))
    render(<PlayGenreButton identity="s:rock" load={load} />)
    fireEvent.click(screen.getByRole('button', { name: 'Play genre' }))
    expect(screen.getByRole('button', { name: 'Loading genre…' })).toBeDisabled()
    const songs = [{ id: 'song', title: 'Song' }]
    await act(async () => complete(songs))
    expect(load).toHaveBeenCalledTimes(1)
    expect(fixture.playGenre).toHaveBeenCalledWith(songs)
    expect(screen.getByRole('button', { name: 'Play genre' })).toBeEnabled()
  })

  it('allows retry after a failure and handles an empty genre', async () => {
    const load = vi.fn().mockRejectedValueOnce(new Error('Network unavailable')).mockResolvedValueOnce([])
    render(<PlayGenreButton identity="s:rock" load={load} />)
    fireEvent.click(screen.getByRole('button', { name: 'Play genre' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Network unavailable')
    fireEvent.click(screen.getByRole('button', { name: 'Play genre' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('no playable songs'))
    expect(fixture.playGenre).not.toHaveBeenCalled()
  })

  it('cancels stale loads on genre or server changes and on unmount', async () => {
    let complete!: (songs: Song[]) => void
    const load = vi.fn((_signal: AbortSignal) => new Promise<Song[]>((resolve) => { complete = resolve }))
    const view = render(<PlayGenreButton identity="s:rock" load={load} />)
    fireEvent.click(screen.getByRole('button', { name: 'Play genre' }))
    const signal = load.mock.calls[0][0]
    view.rerender(<PlayGenreButton identity="other:jazz" load={load} />)
    expect(signal.aborted).toBe(true)
    await act(async () => complete([{ id: 'stale', title: 'Stale' }]))
    expect(fixture.playGenre).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Play genre' }))
    view.unmount()
    expect(load.mock.calls[1][0].aborted).toBe(true)
  })
})
