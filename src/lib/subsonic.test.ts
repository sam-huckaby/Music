import { afterEach, describe, expect, it, vi } from 'vitest'
import { md5 } from 'js-md5'
import { buildSubsonicUrl, filterMusicArtists, normalizeServerUrl, songArtistRoles, streamUrl, subsonic } from './subsonic'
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

  it('reads playlists in order and sends repeated song IDs without collapsing duplicates', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(new Response(JSON.stringify({ 'subsonic-response': {
        status: 'ok', version: '1.16.1', playlists: { playlist: { id: 'mix', name: 'The Mix', songCount: 2, readonly: false } },
      } })))
      .mockResolvedValueOnce(new Response(JSON.stringify({ 'subsonic-response': {
        status: 'ok', version: '1.16.1', playlist: { id: 'mix', name: 'The Mix', songCount: 2, entry: [
          { id: 'song', title: 'First' }, { id: 'song', title: 'First' },
        ] },
      } })))
      .mockResolvedValueOnce(new Response(JSON.stringify({ 'subsonic-response': {
        status: 'ok', version: '1.16.1', playlist: { id: 'new', name: 'New', songCount: 2 },
      } })))
      .mockResolvedValueOnce(new Response(JSON.stringify({ 'subsonic-response': { status: 'ok', version: '1.16.1' } })))
      .mockResolvedValueOnce(new Response(JSON.stringify({ 'subsonic-response': { status: 'ok', version: '1.16.1' } })))

    await expect(subsonic.getPlaylists(server)).resolves.toEqual([{ id: 'mix', name: 'The Mix', songCount: 2, readonly: false }])
    await expect(subsonic.getPlaylist(server, 'mix')).resolves.toMatchObject({ entry: [{ id: 'song' }, { id: 'song' }] })
    await subsonic.createPlaylist(server, 'New', ['song', 'song'])
    await subsonic.updatePlaylist(server, 'mix', { songIdToAdd: ['song', 'song'], songIndexToRemove: [1] })
    await subsonic.deletePlaylist(server, 'mix')

    const create = new URL(String(fetchMock.mock.calls[2][0]))
    const update = new URL(String(fetchMock.mock.calls[3][0]))
    expect(create.pathname).toBe('/rest/createPlaylist.view')
    expect(create.searchParams.getAll('songId')).toEqual(['song', 'song'])
    expect(update.searchParams.getAll('songIdToAdd')).toEqual(['song', 'song'])
    expect(update.searchParams.getAll('songIndexToRemove')).toEqual(['1'])
    const deletion = new URL(String(fetchMock.mock.calls[4][0]))
    expect(deletion.pathname).toBe('/rest/deletePlaylist.view')
    expect(deletion.searchParams.get('id')).toBe('mix')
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

  it('parses audiobook catalog and progress responses from dedicated endpoints', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': { status: 'ok', version: '1.16.1', audiobooks: { album: { id: 'book-1', name: 'The Book' } } },
      })))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': { status: 'ok', version: '1.16.1', audiobookAuthors: { author: { id: 'author-1', name: 'The Author', albumCount: 1 } } },
      })))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': { status: 'ok', version: '1.16.1', audiobookGenres: { genre: { value: 'fantasy', name: 'Fantasy', albumCount: 1, songCount: 12 } } },
      })))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        'subsonic-response': { status: 'ok', version: '1.16.1', audiobookProgress: { albumId: 'book-1', trackId: 'chapter-2', positionMs: 45000, completed: false } },
      })))

    await expect(subsonic.getAudiobooks(server, 'byGenre', 41, 40, 'fantasy')).resolves.toEqual([{ id: 'book-1', name: 'The Book' }])
    await expect(subsonic.getAudiobookAuthors(server)).resolves.toEqual([{ id: 'author-1', name: 'The Author', albumCount: 1 }])
    await expect(subsonic.getAudiobookGenres(server)).resolves.toEqual([{ value: 'fantasy', name: 'Fantasy', albumCount: 1, songCount: 12 }])
    await expect(subsonic.getAudiobookProgress(server, 'book-1')).resolves.toEqual({ albumId: 'book-1', trackId: 'chapter-2', positionMs: 45000, completed: false })

    const booksUrl = new URL(String(fetchMock.mock.calls[0][0]))
    expect(booksUrl.pathname).toBe('/rest/getAudiobooks.view')
    expect(booksUrl.searchParams.get('type')).toBe('byGenre')
    expect(booksUrl.searchParams.get('size')).toBe('41')
    expect(booksUrl.searchParams.get('offset')).toBe('40')
    expect(booksUrl.searchParams.get('genre')).toBe('fantasy')
  })

  it('keeps authors with music albums or credits while excluding audiobook-only authors', async () => {
    const artists = [
      { id: 'dumas', name: 'Alexandre Dumas' },
      { id: 'mixed', name: 'Mixed Artist' },
      { id: 'guest', name: 'Guest Author' },
      { id: 'musician', name: 'Musician' },
    ]
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = new URL(String(input))
      const id = url.searchParams.get('id')
      let data: Record<string, unknown> = {}
      switch (url.pathname) {
        case '/rest/getAudiobookAuthors.view':
          data = { audiobookAuthors: { author: artists.slice(0, 3) } }
          break
        case '/rest/getArtist.view':
          data = { artist: { album: id === 'mixed' ? [{ id: 'book' }, { id: 'music-album' }] : { id: 'book' } } }
          break
        case '/rest/getAudiobookAuthor.view':
          data = { audiobookAuthor: { album: { id: 'book' } } }
          break
        case '/rest/search3.view':
          data = { searchResult3: { song: id === 'guest' || url.searchParams.get('query') === 'Guest Author'
            ? [{ id: 'song', title: 'Song', albumId: 'music-album', contributors: [{ role: 'writer', artist: { id: 'guest', name: 'Guest Author' } }] }]
            : [{ id: 'chapter', title: 'Chapter', artistId: 'dumas', albumId: 'book' }] } }
          break
      }
      return new Response(JSON.stringify({ 'subsonic-response': { status: 'ok', version: '1.16.1', ...data } }))
    })

    await expect(filterMusicArtists(server, artists)).resolves.toEqual(artists.slice(1))
  })

  it('does not hide artists if the audiobook author endpoint is unavailable', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(JSON.stringify({
      'subsonic-response': { status: 'failed', version: '1.16.1', error: { message: 'Unsupported endpoint' } },
    })))
    const artists = [{ id: 'a', name: 'Musician' }]
    await expect(filterMusicArtists(server, artists)).resolves.toEqual(artists)
  })

  it('sends rounded audiobook progress without scrobbling', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(JSON.stringify({
      'subsonic-response': { status: 'ok', version: '1.16.1' },
    })))

    await subsonic.saveAudiobookProgress(server, 'book-1', 'chapter-3', 1234.6, false)
    const url = new URL(String(fetchMock.mock.calls[0][0]))
    expect(url.pathname).toBe('/rest/saveAudiobookProgress.view')
    expect(url.searchParams.get('id')).toBe('book-1')
    expect(url.searchParams.get('trackId')).toBe('chapter-3')
    expect(url.searchParams.get('positionMs')).toBe('1235')
    expect(url.searchParams.get('completed')).toBe('false')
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
