import { describe, expect, it } from 'vitest'
import { createShuffleOrder, emptyQueue, MAX_QUEUE_HISTORY, MAX_UPCOMING_TRACKS, queueReducer, type QueueState } from './queue'
import type { Song } from '../types'

const songs: Song[] = [
  { id: 'one', title: 'One' },
  { id: 'two', title: 'Two' },
  { id: 'three', title: 'Three' },
  { id: 'four', title: 'Four' },
]

function queue(source: Song[], index: number): QueueState {
  return queueReducer(emptyQueue, { type: 'replace', songs: source, index })
}

const ids = (state: QueueState) => state.songs.map((song) => song.id)

function shuffle(state: QueueState, random: () => number = () => 0): QueueState {
  return queueReducer(state, {
    type: 'toggle-shuffle',
    shuffleOrder: createShuffleOrder(state.songs.length - state.index - 1, random),
  })
}

describe('queueReducer', () => {
  it('starts a replaced queue at the selected song', () => {
    const state = queueReducer(emptyQueue, { type: 'replace', songs, index: 2 })

    expect(state.index).toBe(2)
    expect(state.songs).toEqual(songs)
  })

  it('appends one song without changing the active track', () => {
    const state = queue(songs.slice(0, 3), 1)
    const active = state.songs[state.index]
    const next = queueReducer(state, { type: 'append', song: songs[3] })

    expect(next.songs).toEqual(songs)
    expect(next.index).toBe(1)
    expect(next.songs[next.index]).toBe(active)
  })

  it('starts playback when appending to an empty queue', () => {
    const state = queueReducer(emptyQueue, { type: 'append', song: songs[0] })
    expect(state.songs).toEqual([songs[0]])
    expect(state.index).toBe(0)
  })

  it('removes only the selected duplicate occurrence from both orders', () => {
    const duplicate = { id: 'same', title: 'Same song' }
    const state = queue([songs[0], duplicate, duplicate], 0)
    const removedId = state.occurrenceIds[1]
    const keptId = state.occurrenceIds[2]
    const next = queueReducer(state, { type: 'remove', index: 1 })

    expect(next.songs).toEqual([songs[0], duplicate])
    expect(next.occurrenceIds).toContain(keptId)
    expect(next.occurrenceIds).not.toContain(removedId)
    expect(next.canonicalOrder).toEqual([state.occurrenceIds[0], keptId])
    expect(queueReducer(state, { type: 'remove', index: 0 })).toBe(state)
  })

  it('keeps the next track from moving into the active position', () => {
    const state = queue(songs, 1)
    expect(queueReducer(state, { type: 'move', index: 2, direction: -1 })).toBe(state)
  })

  it('reorders later upcoming tracks within queue boundaries', () => {
    const state = queue(songs, 0)
    const movedUp = queueReducer(state, { type: 'move', index: 3, direction: -1 })

    expect(ids(movedUp)).toEqual(['one', 'two', 'four', 'three'])
    expect(movedUp.index).toBe(0)
    expect(queueReducer(movedUp, { type: 'move', index: 3, direction: 1 })).toBe(movedUp)
  })

  it('clears upcoming occurrences while retaining the current song and history', () => {
    const state = queue(songs, 1)
    const cleared = queueReducer(state, { type: 'clear-upcoming' })
    expect(ids(cleared)).toEqual(['one', 'two'])
    expect(cleared.index).toBe(1)
    expect(cleared.occurrenceIds).toEqual(state.occurrenceIds.slice(0, 2))
    expect(cleared.canonicalOrder).toEqual(state.canonicalOrder.slice(0, 2))
    expect(queueReducer(cleared, { type: 'clear-upcoming' })).toBe(cleared)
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
    const state = queue(fullQueue, 0)
    expect(queueReducer(state, { type: 'append', song: { id: 'extra', title: 'Extra' } })).toBe(state)
  })

  it('prunes history as playback advances', () => {
    const longQueue = Array.from({ length: 100 }, (_, index) => ({ id: String(index), title: `Song ${index}` }))
    let state = queue(longQueue, 0)
    for (let count = 0; count < 26; count += 1) state = queueReducer(state, { type: 'next' })

    expect(state.index).toBe(MAX_QUEUE_HISTORY)
    expect(state.songs[0].id).toBe('6')
    expect(state.songs[state.index].id).toBe('26')
  })

  it('moves a manually skipped track to the end when repeat is active', () => {
    const state = queue(songs, 1)
    const repeated = queueReducer(state, { type: 'next', repeat: true })

    expect(ids(repeated)).toEqual(['one', 'three', 'four', 'two'])
    expect(repeated.index).toBe(1)
    expect(repeated.songs[repeated.index].id).toBe('three')
  })

  it('cycles a one-song queue without duplicating it', () => {
    const state = queue([songs[0]], 0)
    const repeated = queueReducer(state, { type: 'next', repeat: true })
    expect(repeated.songs).toEqual(state.songs)
    expect(repeated).not.toBe(state)
  })

  it('cycles a full upcoming queue without exceeding its limit', () => {
    const fullQueue = Array.from({ length: MAX_UPCOMING_TRACKS + 1 }, (_, index) => ({ id: String(index), title: `Song ${index}` }))
    const state = queue(fullQueue, 0)
    const repeated = queueReducer(state, { type: 'next', repeat: true })

    expect(repeated.songs).toHaveLength(fullQueue.length)
    expect(repeated.songs[0].id).toBe('1')
    expect(repeated.songs.at(-1)?.id).toBe('0')
    expect(repeated.songs.length - repeated.index - 1).toBe(MAX_UPCOMING_TRACKS)
  })

  it('shuffles only upcoming occurrences and restores their canonical order', () => {
    const state = queue(songs, 0)
    const shuffled = shuffle(state)

    expect(ids(shuffled)).toEqual(['one', 'three', 'four', 'two'])
    expect(shuffled.songs[shuffled.index]).toBe(state.songs[state.index])
    expect(shuffled.songs.slice(0, shuffled.index + 1)).toEqual(state.songs.slice(0, state.index + 1))
    expect(ids(queueReducer(shuffled, { type: 'toggle-shuffle' }))).toEqual(['one', 'two', 'three', 'four'])
  })

  it('tracks duplicate songs as distinct occurrences through shuffle and restore', () => {
    const duplicate = { id: 'same', title: 'Same song' }
    const state = queue([songs[0], duplicate, songs[1], duplicate], 0)
    const canonicalIds = state.occurrenceIds
    const shuffled = shuffle(state)
    const restored = queueReducer(shuffled, { type: 'toggle-shuffle' })

    expect(shuffled.occurrenceIds).toEqual([canonicalIds[0], canonicalIds[2], canonicalIds[3], canonicalIds[1]])
    expect(restored.occurrenceIds).toEqual(canonicalIds)
    expect(restored.songs).toEqual(state.songs)
  })

  it('performs a fresh Fisher-Yates shuffle each time it is enabled', () => {
    const state = queue(songs, 0)
    const first = shuffle(state)
    const restored = queueReducer(first, { type: 'toggle-shuffle' })
    const second = shuffle(restored, () => 0.99)

    expect(ids(first)).toEqual(['one', 'three', 'four', 'two'])
    expect(ids(second)).toEqual(['one', 'three', 'two', 'four'])
    expect(second.shuffleEnabled).toBe(true)
  })

  it('appends to the end of both active and canonical order while shuffled', () => {
    const shuffled = shuffle(queue(songs.slice(0, 3), 0))
    const appended = queueReducer(shuffled, { type: 'append', song: songs[3] })

    expect(ids(appended).at(-1)).toBe('four')
    expect(ids(queueReducer(appended, { type: 'toggle-shuffle' }))).toEqual(['one', 'two', 'three', 'four'])
  })

  it('shuffles upcoming tracks when replacing an active shuffled queue', () => {
    const active = shuffle(queue(songs, 0))
    const replaced = queueReducer(active, {
      type: 'replace',
      songs,
      index: 1,
      shuffleOrder: createShuffleOrder(2, () => 0),
    })

    expect(ids(replaced)).toEqual(['one', 'two', 'four', 'three'])
    expect(replaced.songs[replaced.index]).toBe(songs[1])
  })

  it('updates canonical relationships for manual moves while shuffled', () => {
    const shuffled = shuffle(queue(songs, 0))
    const moved = queueReducer(shuffled, { type: 'move', index: 3, direction: -1 })
    const restored = queueReducer(moved, { type: 'toggle-shuffle' })

    expect(ids(shuffled)).toEqual(['one', 'three', 'four', 'two'])
    expect(ids(moved)).toEqual(['one', 'three', 'two', 'four'])
    expect(ids(restored)).toEqual(['one', 'three', 'two', 'four'])
  })

  it('retains the active shuffled order during repeat without changing canonical order', () => {
    const shuffled = shuffle(queue(songs, 0))
    const repeated = queueReducer(shuffled, { type: 'next', repeat: true })

    expect(ids(repeated)).toEqual(['three', 'four', 'two', 'one'])
    expect(repeated.shuffleEnabled).toBe(true)
    expect(repeated.canonicalOrder).toEqual(shuffled.canonicalOrder)
  })

  it('never changes history when toggling shuffle', () => {
    const state = queue(songs, 2)
    const historyAndCurrent = state.occurrenceIds.slice(0, state.index + 1)
    const shuffled = shuffle(state)

    expect(shuffled.occurrenceIds.slice(0, shuffled.index + 1)).toEqual(historyAndCurrent)
    expect(shuffled.songs.slice(0, shuffled.index + 1)).toEqual(songs.slice(0, 3))
  })

  it('retains canonical placement when previous makes a track upcoming again', () => {
    const shuffled = shuffle(queue(songs, 0))
    const advanced = queueReducer(shuffled, { type: 'next' })
    const previous = queueReducer(advanced, { type: 'previous' })
    const restored = queueReducer(previous, { type: 'toggle-shuffle' })

    expect(ids(restored)).toEqual(['one', 'two', 'three', 'four'])
  })
})
