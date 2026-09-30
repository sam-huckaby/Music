import { afterEach, describe, expect, it, vi } from 'vitest'
import { md5 } from 'js-md5'
import { buildSubsonicUrl, normalizeServerUrl, songArtistRoles, streamUrl, subsonic } from './subsonic'
import type { ServerProfile } from '../types'

const server: ServerProfile = {
  id: 'home',
  name: 'Home',
  url: 'http://music.local:4533/',
  username: 'listener',
  password: 'secret phrase',
}

afterEach(() => vi.restoreAllMocks())

describe('Subsonic client', () => {
  it('normalizes base and REST URLs', () => {
    expect(normalizeServerUrl(' http://music.local:4533/rest/ ')).toBe('http://music.local:4533')
    expect(normalizeServerUrl('http://music.local:4533///')).toBe('http://music.local:4533')
  })

  it('builds token-authenticated URLs without exposing the password', () => {
    const url = new URL(buildSubsonicUrl(server, 'stream', { id: 'song-1', maxBitRate: 192 }))
    const salt = url.searchParams.get('s')!

    expect(url.pathname).toBe('/rest/stream.view')
    expect(url.searchParams.get('u')).toBe('listener')
    expect(url.searchParams.get('c')).toBe('music')
    expect(url.searchParams.get('t')).toBe(md5(`secret phrase${salt}`))
    expect(url.searchParams.get('id')).toBe('song-1')
    expect(url.searchParams.get('maxBitRate')).toBe('192')
    expect(url.toString()).not.toContain('secret%20phrase')
  })

  it('requests MP3 only for compatibility fallback streams', () => {
    const song = { id: 'wma-song', title: 'Legacy track' }
    const original = new URL(streamUrl(server, song))
    const fallback = new URL(streamUrl(server, song, 'mp3'))

    expect(original.searchParams.has('format')).toBe(false)
    expect(fallback.searchParams.get('format')).toBe('mp3')
    expect(fallback.searchParams.get('id')).toBe('wma-song')
  })

  it('normalizes grouped Navidrome search results', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(JSON.stringify({
      'subsonic-response': {
        status: 'ok',
        version: '1.16.1',
        searchResult3: {
          artist: { id: 'artist-1', name: 'Low' },
          album: [{ id: 'album-1', name: 'Things We Lost in the Fire' }],
        },
      },
    })))

    await expect(subsonic.search(server, 'low')).resolves.toEqual({
      artist: [{ id: 'artist-1', name: 'Low' }],
      album: [{ id: 'album-1', name: 'Things We Lost in the Fire' }],
      song: [],
    })
  })

  it('requests and normalizes genres, genre albums, and genre songs', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': { status: 'ok', version: '1.16.1', genres: { genre: { value: 'R&B / Soul', albumCount: 3, songCount: 30 } } },
      })))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': { status: 'ok', version: '1.16.1', albumList2: { album: { id: 'album-1', name: 'Soul Album' } } },
      })))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': { status: 'ok', version: '1.16.1', songsByGenre: { song: { id: 'song-1', title: 'Soul Song' } } },
      })))

    await expect(subsonic.getGenres(server)).resolves.toEqual([{ value: 'R&B / Soul', albumCount: 3, songCount: 30 }])
    await expect(subsonic.getAlbumList2(server, 'byGenre', 40, 80, 'R&B / Soul')).resolves.toEqual([{ id: 'album-1', name: 'Soul Album' }])
    await expect(subsonic.getSongsByGenre(server, 'R&B / Soul', 50, 100)).resolves.toEqual([{ id: 'song-1', title: 'Soul Song' }])

    const albumUrl = new URL(String(fetchMock.mock.calls[1][0]))
    expect(albumUrl.pathname).toBe('/rest/getAlbumList2.view')
    expect(albumUrl.searchParams.get('type')).toBe('byGenre')
    expect(albumUrl.searchParams.get('genre')).toBe('R&B / Soul')
    expect(albumUrl.searchParams.get('size')).toBe('40')
    expect(albumUrl.searchParams.get('offset')).toBe('80')
    const songUrl = new URL(String(fetchMock.mock.calls[2][0]))
    expect(songUrl.pathname).toBe('/rest/getSongsByGenre.view')
    expect(songUrl.searchParams.get('genre')).toBe('R&B / Soul')
    expect(songUrl.searchParams.get('count')).toBe('50')
    expect(songUrl.searchParams.get('offset')).toBe('100')
  })

  it('keeps direct search results when genre augmentation fails', async () => {
    vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': { status: 'ok', version: '1.16.1', searchResult3: { album: [{ id: 'direct', name: 'Rock' }] } },
      })))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': { status: 'failed', version: '1.16.1', error: { code: 0, message: 'Genres unavailable' } },
      })))

    await expect(subsonic.searchWithGenres(server, 'rock')).resolves.toEqual({
      artist: [],
      album: [{ id: 'direct', name: 'Rock' }],
      song: [],
    })
  })

  it('surfaces Subsonic error messages', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(JSON.stringify({
      'subsonic-response': {
        status: 'failed',
        version: '1.16.1',
        error: { code: 40, message: 'Wrong username or password' },
      },
    })))

    await expect(subsonic.ping(server)).rejects.toThrow('Wrong username or password')
  })

  it('forwards cancellation without replacing it with a connection error', async () => {
    const controller = new AbortController()
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockImplementation((_url, init) => new Promise((_resolve, reject) => {
      init?.signal?.addEventListener('abort', () => reject(new DOMException('Cancelled', 'AbortError')))
    }))

    const request = subsonic.search(server, 'slow search', 30, controller.signal)
    controller.abort()

    await expect(request).rejects.toMatchObject({ name: 'AbortError' })
    expect(fetchMock.mock.calls[0][1]?.signal).toBe(controller.signal)
  })

  it('pages artist songs and keeps only exact artist IDs', async () => {
    const firstPage = [
      { id: 'exact', title: 'Exact match', artistId: 'artist-1' },
      ...Array.from({ length: 249 }, (_, index) => ({
        id: `other-${index}`,
        title: `Other ${index}`,
        artistId: 'artist-2',
      })),
    ]
    const fetchMock = vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': {
          status: 'ok',
          version: '1.16.1',
          searchResult3: { song: firstPage },
        },
      })))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': {
          status: 'ok',
          version: '1.16.1',
          searchResult3: {
            song: [
              { id: 'featured', title: 'Featured match', artistId: 'artist-2', artists: [{ id: 'artist-1', name: 'Low' }] },
              { id: 'wrong', title: 'Similar name', artistId: 'artist-3' },
            ],
          },
        },
      })))

    await expect(subsonic.artistSongPage(server, 'artist-1', { query: 'Low', offset: 0, broad: false })).resolves.toMatchObject({
      songs: [{ id: 'exact', title: 'Exact match', artistId: 'artist-1' }],
      scanned: 250,
    })
    await expect(subsonic.artistSongPage(server, 'artist-1', { query: 'Low', offset: 250, broad: false })).resolves.toMatchObject({
      songs: [{ id: 'featured', title: 'Featured match', artistId: 'artist-2', artists: [{ id: 'artist-1', name: 'Low' }] }],
      scanned: 2,
    })

    expect(fetchMock).toHaveBeenCalledTimes(2)
    const secondUrl = new URL(String(fetchMock.mock.calls[1][0]))
    expect(secondUrl.searchParams.get('songOffset')).toBe('250')
    expect(secondUrl.searchParams.get('artistCount')).toBe('0')
    expect(secondUrl.searchParams.get('albumCount')).toBe('0')
  })

  it('identifies every OpenSubsonic artist relationship and contributor role', () => {
    const song = {
      id: 'song-1',
      title: 'Credits',
      artistId: 'artist-1',
      artists: [{ id: 'artist-2', name: 'Guest' }],
      albumArtists: [{ id: 'artist-3', name: 'Album Owner' }],
      contributors: [
        { role: 'composer', artist: { id: 'artist-4', name: 'Writer' } },
        { role: 'performer', subRole: 'Bass', artist: { id: 'artist-4', name: 'Writer' } },
      ],
    }

    expect(songArtistRoles(song, 'artist-1')).toEqual(['Primary artist'])
    expect(songArtistRoles(song, 'artist-2')).toEqual(['Track artist'])
    expect(songArtistRoles(song, 'artist-3')).toEqual(['Album artist'])
    expect(songArtistRoles(song, 'artist-4')).toEqual(['Composer', 'Performer · Bass'])
  })

  it('only performs a broad credit scan when explicitly requested', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': {
          status: 'ok',
          version: '1.16.1',
          searchResult3: {},
        },
      })))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': {
          status: 'ok',
          version: '1.16.1',
          searchResult3: {
            song: [{
              id: 'credited-song',
              title: 'Hidden Credit',
              contributors: [{ role: 'lyricist', artist: { id: 'artist-4', name: 'Writer' } }],
            }],
          },
        },
      })))

    await expect(subsonic.artistSongPage(server, 'artist-4', { query: 'Writer', offset: 0, broad: false })).resolves.toMatchObject({ songs: [] })
    expect(fetchMock).toHaveBeenCalledTimes(1)

    await expect(subsonic.artistSongPage(server, 'artist-4', { query: '', offset: 0, broad: true })).resolves.toMatchObject({
      songs: [{
        id: 'credited-song',
        title: 'Hidden Credit',
        contributors: [{ role: 'lyricist', artist: { id: 'artist-4', name: 'Writer' } }],
      }],
    })

    expect(new URL(String(fetchMock.mock.calls[0][0])).searchParams.get('query')).toBe('Writer')
    expect(new URL(String(fetchMock.mock.calls[1][0])).searchParams.get('query')).toBe('')
  })
})
