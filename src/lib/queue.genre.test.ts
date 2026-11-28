import { describe, expect, it } from 'vitest'
import { createShuffleOrder, emptyQueue, MAX_UPCOMING_TRACKS, queueReducer } from './queue'

const songs = Array.from({ length: 650 }, (_, i) => ({ id: String(i), title: `Song ${i}` }))
const genre = () => queueReducer({ ...emptyQueue, shuffleEnabled: true }, { type: 'replace', songs, index: 0, fullGenre: true })

describe('full genre queues', () => {
  it('disables existing shuffle and plays every track through a bounded visible queue', () => {
    let state = genre()
    expect(state.shuffleEnabled).toBe(false)
    const played: string[] = []
    for (let i = 0; i < songs.length; i++) {
      played.push(state.songs[state.index].id)
      expect(state.songs.length - state.index - 1).toBeLessThanOrEqual(MAX_UPCOMING_TRACKS)
      state = queueReducer(state, { type: 'next' })
    }
    expect(played).toEqual(songs.map((song) => song.id))
  })

  it('shuffles across the backlog and restores the unplayed canonical order', () => {
    let state = genre()
    state = queueReducer(state, { type: 'toggle-shuffle', shuffleOrder: createShuffleOrder(songs.length - 1, () => 0) })
    expect(state.songs[0].id).toBe('0')
    state = queueReducer(state, { type: 'next' })
    const current = state.songs[state.index]
    state = queueReducer(state, { type: 'toggle-shuffle' })
    expect(state.songs[state.index]).toBe(current)
    expect([...state.songs.slice(state.index + 1), ...(state.pendingSongs ?? [])].map((song) => song.id))
      .toEqual(songs.slice(1).filter((song) => song.id !== current.id).map((song) => song.id))
  })

  it('refills after removal and discards the backlog on clear or replacement', () => {
    let state = queueReducer(genre(), { type: 'remove', index: 1 })
    expect(state.songs).toHaveLength(201)
    expect(state.songs[1].id).toBe('2')
    expect(state.songs.at(-1)?.id).toBe('201')
    state = queueReducer(state, { type: 'clear-upcoming' })
    expect(state.songs.map((song) => song.id)).toEqual(['0'])
    expect(state.pendingSongs).toEqual([])
    const replaced = queueReducer(genre(), { type: 'replace', songs: songs.slice(0, 2), index: 0 })
    expect(replaced.pendingSongs).toEqual([])
    expect(queueReducer(genre(), { type: 'clear' }).pendingSongs).toEqual([])
  })

  it('repeats through the complete genre before recycling the first song', () => {
    let state = genre()
    for (const song of songs) {
      expect(state.songs[state.index].id).toBe(song.id)
      state = queueReducer(state, { type: 'next', repeat: true })
    }
    expect(state.songs[state.index].id).toBe('0')
  })
})
