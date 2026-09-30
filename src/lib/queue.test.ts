import { describe, expect, it } from 'vitest'
import { emptyQueue, MAX_QUEUE_HISTORY, MAX_UPCOMING_TRACKS, queueReducer, type QueueState } from './queue'
import type { Song } from '../types'

const songs: Song[] = [
  { id: 'one', title: 'One' },
  { id: 'two', title: 'Two' },
  { id: 'three', title: 'Three' },
  { id: 'four', title: 'Four' },
]

describe('queueReducer', () => {
  it('starts a replaced queue at the selected song', () => {
    const state = queueReducer(emptyQueue, { type: 'replace', songs, index: 2 })

    expect(state.index).toBe(2)
    expect(state.songs).toEqual(songs)
  })

  it('appends one song without changing the active track', () => {
    const state: QueueState = { songs: songs.slice(0, 3), index: 1 }
    const active = state.songs[state.index]
    const next = queueReducer(state, { type: 'append', song: songs[3] })

    expect(next.songs).toEqual(songs)
    expect(next.index).toBe(1)
    expect(next.songs[next.index]).toBe(active)
  })

  it('starts playback when appending to an empty queue', () => {
    expect(queueReducer(emptyQueue, { type: 'append', song: songs[0] })).toEqual({
      songs: [songs[0]],
      index: 0,
    })
  })

  it('removes only the selected upcoming occurrence', () => {
    const duplicate = { id: 'same', title: 'Same song' }
    const state: QueueState = { songs: [songs[0], duplicate, duplicate], index: 0 }

    expect(queueReducer(state, { type: 'remove', index: 1 })).toEqual({ songs: [songs[0], duplicate], index: 0 })
    expect(queueReducer(state, { type: 'remove', index: 0 })).toBe(state)
  })

  it('keeps the next track from moving into the active position', () => {
    const state: QueueState = { songs, index: 1 }

    expect(queueReducer(state, { type: 'move', index: 2, direction: -1 })).toBe(state)
  })

  it('reorders later upcoming tracks within queue boundaries', () => {
    const state: QueueState = { songs, index: 0 }
    const movedUp = queueReducer(state, { type: 'move', index: 3, direction: -1 })

    expect(movedUp.songs.map((song) => song.id)).toEqual(['one', 'two', 'four', 'three'])
    expect(movedUp.index).toBe(0)
    expect(queueReducer(movedUp, { type: 'move', index: 3, direction: 1 })).toBe(movedUp)
  })

  it('bounds replacement queues around the selected track', () => {
    const largeQueue = Array.from({ length: 300 }, (_, index) => ({ id: String(index), title: `Song ${index}` }))
    const state = queueReducer(emptyQueue, { type: 'replace', songs: largeQueue, index: 50 })

    expect(state.songs).toHaveLength(MAX_QUEUE_HISTORY + 1 + MAX_UPCOMING_TRACKS)
    expect(state.index).toBe(MAX_QUEUE_HISTORY)
    expect(state.songs[state.index].id).toBe('50')
  })

  it('refuses additions after 200 upcoming tracks', () => {
    const fullQueue = Array.from({ length: MAX_UPCOMING_TRACKS + 1 }, (_, index) => ({ id: String(index), title: `Song ${index}` }))
    const state: QueueState = { songs: fullQueue, index: 0 }

    expect(queueReducer(state, { type: 'append', song: { id: 'extra', title: 'Extra' } })).toBe(state)
  })

  it('prunes history as playback advances', () => {
    const longQueue = Array.from({ length: 100 }, (_, index) => ({ id: String(index), title: `Song ${index}` }))
    const state: QueueState = { songs: longQueue, index: 25 }
    const next = queueReducer(state, { type: 'next' })

    expect(next.index).toBe(MAX_QUEUE_HISTORY)
    expect(next.songs[0].id).toBe('6')
    expect(next.songs[next.index].id).toBe('26')
  })

  it('moves a completed track to the end without changing the current boundary', () => {
    const state: QueueState = { songs, index: 1 }
    const repeated = queueReducer(state, { type: 'repeat' })

    expect(repeated.songs.map((song) => song.id)).toEqual(['one', 'three', 'four', 'two'])
    expect(repeated.index).toBe(1)
    expect(repeated.songs[repeated.index].id).toBe('three')
  })

  it('cycles a one-song queue without duplicating it', () => {
    const state: QueueState = { songs: [songs[0]], index: 0 }
    const repeated = queueReducer(state, { type: 'repeat' })

    expect(repeated).toEqual(state)
    expect(repeated).not.toBe(state)
  })

  it('cycles a full upcoming queue without exceeding its limit', () => {
    const fullQueue = Array.from({ length: MAX_UPCOMING_TRACKS + 1 }, (_, index) => ({ id: String(index), title: `Song ${index}` }))
    const state: QueueState = { songs: fullQueue, index: 0 }
    const repeated = queueReducer(state, { type: 'repeat' })

    expect(repeated.songs).toHaveLength(fullQueue.length)
    expect(repeated.songs[0].id).toBe('1')
    expect(repeated.songs.at(-1)?.id).toBe('0')
    expect(repeated.songs.length - repeated.index - 1).toBe(MAX_UPCOMING_TRACKS)
  })
})
