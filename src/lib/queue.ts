import type { Song } from '../types'

export interface QueueState {
  songs: Song[]
  index: number
  occurrenceIds: string[]
  canonicalOrder: string[]
  nextOccurrenceId: number
  shuffleEnabled: boolean
  pendingSongs?: Song[]
  pendingOccurrenceIds?: string[]
}

export const MAX_QUEUE_HISTORY = 20
export const MAX_UPCOMING_TRACKS = 200

export type QueueAction =
  | { type: 'replace'; songs: Song[]; index: number; shuffleOrder?: number[]; fullGenre?: boolean }
  | { type: 'append'; song: Song }
  | { type: 'select'; index: number }
  | { type: 'next'; repeat?: boolean }
  | { type: 'previous' }
  | { type: 'remove'; index: number }
  | { type: 'move'; index: number; direction: -1 | 1 }
  | { type: 'toggle-shuffle'; shuffleOrder?: number[] }
  | { type: 'clear' }
  | { type: 'clear-upcoming' }

export const emptyQueue: QueueState = {
  songs: [],
  index: -1,
  occurrenceIds: [],
  canonicalOrder: [],
  nextOccurrenceId: 0,
  shuffleEnabled: false,
}

export function queueReducer(state: QueueState, action: QueueAction): QueueState {
  const expanded = state.pendingSongs?.length ? {
    ...state,
    songs: [...state.songs, ...state.pendingSongs],
    occurrenceIds: [...state.occurrenceIds, ...(state.pendingOccurrenceIds ?? [])],
  } : state
  const result = reduceQueue(expanded, action)
  if (result === expanded) return state
  const end = result.index + MAX_UPCOMING_TRACKS + 1
  if (!state.pendingSongs?.length && result.songs.length <= end) return result
  return {
    ...result,
    songs: result.songs.slice(0, end),
    occurrenceIds: result.occurrenceIds.slice(0, end),
    pendingSongs: result.songs.slice(end),
    pendingOccurrenceIds: result.occurrenceIds.slice(end),
  }
}

function reduceQueue(state: QueueState, action: QueueAction): QueueState {
  switch (action.type) {
    case 'replace': {
      if (!action.songs.length) return state
      const selectedIndex = Math.min(Math.max(action.index, 0), action.songs.length - 1)
      const start = Math.max(0, selectedIndex - MAX_QUEUE_HISTORY)
      const songs = action.songs.slice(start, action.fullGenre ? undefined : selectedIndex + MAX_UPCOMING_TRACKS + 1)
      const index = selectedIndex - start
      const occurrenceIds = songs.map((_, offset) => `queue-${state.nextOccurrenceId + offset}`)
      const nextState = {
        ...state,
        songs,
        index,
        occurrenceIds,
        canonicalOrder: occurrenceIds,
        nextOccurrenceId: state.nextOccurrenceId + songs.length,
        shuffleEnabled: action.fullGenre ? false : state.shuffleEnabled,
      }
      return nextState.shuffleEnabled ? shuffleUpcoming(nextState, action.shuffleOrder) : nextState
    }
    case 'append': {
      const upcoming = state.songs.length - state.index - 1
      if (upcoming >= MAX_UPCOMING_TRACKS) return state
      const occurrenceId = `queue-${state.nextOccurrenceId}`
      return state.songs.length
        ? {
            ...state,
            songs: [...state.songs, action.song],
            occurrenceIds: [...state.occurrenceIds, occurrenceId],
            canonicalOrder: [...state.canonicalOrder, occurrenceId],
            nextOccurrenceId: state.nextOccurrenceId + 1,
          }
        : {
            ...state,
            songs: [action.song],
            index: 0,
            occurrenceIds: [occurrenceId],
            canonicalOrder: [occurrenceId],
            nextOccurrenceId: state.nextOccurrenceId + 1,
          }
    }
    case 'select': {
      if (action.index < 0 || action.index >= state.songs.length) return state
      return advanceTo(state, action.index)
    }
    case 'next': {
      if (!action.repeat) {
        return state.index + 1 < state.songs.length ? advanceTo(state, state.index + 1) : state
      }
      if (state.index < 0 || state.index >= state.songs.length) return state
      const songs = [...state.songs]
      const occurrenceIds = [...state.occurrenceIds]
      const [completed] = songs.splice(state.index, 1)
      const [completedId] = occurrenceIds.splice(state.index, 1)
      songs.push(completed)
      occurrenceIds.push(completedId)
      return { ...state, songs, occurrenceIds }
    }
    case 'previous': {
      if (state.index <= 0) return state
      return { ...state, index: state.index - 1 }
    }
    case 'remove': {
      if (action.index <= state.index || action.index >= state.songs.length) return state
      const removedId = state.occurrenceIds[action.index]
      return {
        ...state,
        songs: state.songs.filter((_, index) => index !== action.index),
        occurrenceIds: state.occurrenceIds.filter((_, index) => index !== action.index),
        canonicalOrder: state.canonicalOrder.filter((id) => id !== removedId),
      }
    }
    case 'move': {
      const target = action.index + action.direction
      if (
        action.index <= state.index
        || action.index >= state.songs.length
        || target <= state.index
        || target >= state.songs.length
      ) return state
      const songs = [...state.songs]
      const occurrenceIds = [...state.occurrenceIds]
      const movedId = occurrenceIds[action.index]
      const targetId = occurrenceIds[target]
      ;[songs[action.index], songs[target]] = [songs[target], songs[action.index]]
      ;[occurrenceIds[action.index], occurrenceIds[target]] = [occurrenceIds[target], occurrenceIds[action.index]]

      const canonicalOrder = state.canonicalOrder.filter((id) => id !== movedId)
      const targetCanonicalIndex = canonicalOrder.indexOf(targetId)
      canonicalOrder.splice(targetCanonicalIndex + (action.direction === 1 ? 1 : 0), 0, movedId)
      return { ...state, songs, occurrenceIds, canonicalOrder }
    }
    case 'toggle-shuffle':
      return state.shuffleEnabled
        ? restoreCanonicalOrder(state)
        : shuffleUpcoming({ ...state, shuffleEnabled: true }, action.shuffleOrder)
    case 'clear':
      return {
        ...emptyQueue,
        nextOccurrenceId: state.nextOccurrenceId,
        shuffleEnabled: state.shuffleEnabled,
      }
    case 'clear-upcoming': {
      if (state.index < 0 || state.index + 1 >= state.songs.length) return state
      const keep = state.index + 1
      const remainingIds = new Set(state.occurrenceIds.slice(0, keep))
      return {
        ...state,
        songs: state.songs.slice(0, keep),
        occurrenceIds: state.occurrenceIds.slice(0, keep),
        canonicalOrder: state.canonicalOrder.filter((id) => remainingIds.has(id)),
      }
    }
  }
}

function advanceTo(state: QueueState, index: number): QueueState {
  const removeCount = Math.max(0, index - MAX_QUEUE_HISTORY)
  const occurrenceIds = removeCount ? state.occurrenceIds.slice(removeCount) : state.occurrenceIds
  const nextIndex = index - removeCount
  const retainedIds = new Set(occurrenceIds)
  return {
    ...state,
    songs: removeCount ? state.songs.slice(removeCount) : state.songs,
    occurrenceIds,
    index: nextIndex,
    canonicalOrder: state.canonicalOrder.filter((id) => retainedIds.has(id)),
  }
}

function restoreCanonicalOrder(state: QueueState): QueueState {
  const upcomingIds = new Set(state.occurrenceIds.slice(state.index + 1))
  const canonicalUpcoming = state.canonicalOrder.filter((id) => upcomingIds.has(id))
  const upcoming = new Map(
    state.occurrenceIds.slice(state.index + 1).map((id, offset) => [id, state.songs[state.index + offset + 1]]),
  )
  return {
    ...state,
    songs: [...state.songs.slice(0, state.index + 1), ...canonicalUpcoming.map((id) => upcoming.get(id)!)],
    occurrenceIds: [...state.occurrenceIds.slice(0, state.index + 1), ...canonicalUpcoming],
    shuffleEnabled: false,
  }
}

export function createShuffleOrder(length: number, random: () => number = Math.random): number[] {
  const order = Array.from({ length }, (_, index) => index)
  for (let index = order.length - 1; index > 0; index -= 1) {
    const target = Math.floor(random() * (index + 1))
    ;[order[index], order[target]] = [order[target], order[index]]
  }
  if (order.length > 1 && order.every((value, index) => value === index)) {
    ;[order[0], order[1]] = [order[1], order[0]]
  }
  return order
}

function shuffleUpcoming(state: QueueState, shuffleOrder?: number[]): QueueState {
  const entries = state.songs.slice(state.index + 1).map((song, offset) => ({
    song,
    occurrenceId: state.occurrenceIds[state.index + offset + 1],
  }))
  const order = shuffleOrder?.length === entries.length
    ? shuffleOrder
    : Array.from({ length: entries.length }, (_, index) => entries.length - index - 1)
  const shuffled = order.map((index) => entries[index])
  return {
    ...state,
    songs: [...state.songs.slice(0, state.index + 1), ...shuffled.map(({ song }) => song)],
    occurrenceIds: [...state.occurrenceIds.slice(0, state.index + 1), ...shuffled.map(({ occurrenceId }) => occurrenceId)],
  }
}
