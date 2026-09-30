import type { Song } from '../types'

export interface QueueState {
  songs: Song[]
  index: number
}

export const MAX_QUEUE_HISTORY = 20
export const MAX_UPCOMING_TRACKS = 200

export type QueueAction =
  | { type: 'replace'; songs: Song[]; index: number }
  | { type: 'append'; song: Song }
  | { type: 'select'; index: number }
  | { type: 'next' }
  | { type: 'repeat' }
  | { type: 'previous' }
  | { type: 'remove'; index: number }
  | { type: 'move'; index: number; direction: -1 | 1 }
  | { type: 'clear' }

export const emptyQueue: QueueState = { songs: [], index: -1 }

export function queueReducer(state: QueueState, action: QueueAction): QueueState {
  switch (action.type) {
    case 'replace': {
      if (!action.songs.length) return state
      const index = Math.min(Math.max(action.index, 0), action.songs.length - 1)
      const start = Math.max(0, index - MAX_QUEUE_HISTORY)
      return {
        songs: action.songs.slice(start, index + MAX_UPCOMING_TRACKS + 1),
        index: index - start,
      }
    }
    case 'append': {
      const upcoming = state.songs.length - state.index - 1
      if (upcoming >= MAX_UPCOMING_TRACKS) return state
      return state.songs.length
        ? { ...state, songs: [...state.songs, action.song] }
        : { songs: [action.song], index: 0 }
    }
    case 'select': {
      if (action.index < 0 || action.index >= state.songs.length) return state
      return advanceTo(state, action.index)
    }
    case 'next':
      return state.index + 1 < state.songs.length ? advanceTo(state, state.index + 1) : state
    case 'repeat': {
      if (state.index < 0 || state.index >= state.songs.length) return state
      const songs = [...state.songs]
      const [completed] = songs.splice(state.index, 1)
      songs.push(completed)
      return { songs, index: state.index }
    }
    case 'previous':
      return state.index > 0 ? { ...state, index: state.index - 1 } : state
    case 'remove': {
      if (action.index <= state.index || action.index >= state.songs.length) return state
      return { ...state, songs: state.songs.filter((_, index) => index !== action.index) }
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
      ;[songs[action.index], songs[target]] = [songs[target], songs[action.index]]
      return { ...state, songs }
    }
    case 'clear':
      return emptyQueue
  }
}

function advanceTo(state: QueueState, index: number): QueueState {
  const removeCount = Math.max(0, index - MAX_QUEUE_HISTORY)
  return removeCount
    ? { songs: state.songs.slice(removeCount), index: index - removeCount }
    : { ...state, index }
}
