import { afterEach, describe, expect, it, vi } from 'vitest'
import { genreTracks, loadGenreTracks } from './genrePlayback'
import { subsonic } from './subsonic'
import type { AlbumDetail } from '../types'

afterEach(() => vi.restoreAllMocks())

describe('genre playback', () => {
  it('orders albums alphabetically and tracks by disc then track, preserving missing-number order', () => {
    const albums: AlbumDetail[] = [
      { id: 'z', name: 'Zebra', song: [{ id: 'last', title: 'Last' }] },
      { id: 'a', name: 'apple', song: [
        { id: 'd2', title: 'Disc two', discNumber: 2, track: 1 },
        { id: 't2', title: 'Second', track: 2 },
        { id: 't1', title: 'First', track: 1 },
      ] },
      { id: 'b', name: 'Banana', song: [{ id: 'x', title: 'X' }, { id: 'y', title: 'Y' }] },
    ]
    expect(genreTracks(albums).map((song) => song.id)).toEqual(['t1', 't2', 'd2', 'x', 'y', 'last'])
    expect(albums[1].song![0].id).toBe('d2')
  })

  it('loads all album pages and full album tracks rather than genre-tagged songs', async () => {
    const first = Array.from({ length: 200 }, (_, i) => ({ id: String(i), name: `Album ${i}` }))
    const pages = vi.spyOn(subsonic, 'getAlbumList2').mockResolvedValueOnce(first)
      .mockResolvedValueOnce([{ id: 'last', name: 'Zebra' }])
    const details = vi.spyOn(subsonic, 'album').mockImplementation(async (_server, id) => ({
      id, name: id === 'last' ? 'Zebra' : `Album ${id}`, song: [{ id: `song-${id}`, title: id }],
    }))
    const server = { id: 's', name: 'S', url: 'https://music.test', username: 'u', password: 'p' }
    const signal = new AbortController().signal
    const songs = await loadGenreTracks(server, 'Rock', signal)
    expect(songs).toHaveLength(201)
    expect(songs.at(-1)?.id).toBe('song-last')
    expect(pages).toHaveBeenNthCalledWith(2, server, 'byGenre', 200, 200, 'Rock', signal)
    expect(details).toHaveBeenCalledTimes(201)
    expect(details).toHaveBeenCalledWith(server, 'last', signal)
  })
})
