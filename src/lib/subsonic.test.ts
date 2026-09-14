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

  it('pages artist songs and keeps only exact artist IDs', async () => {
    const firstPage = [
      { id: 'exact', title: 'Exact match', artistId: 'artist-1' },
      ...Array.from({ length: 499 }, (_, index) => ({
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

    await expect(subsonic.artistSongs(server, { id: 'artist-1', name: 'Low' })).resolves.toEqual([
      { id: 'exact', title: 'Exact match', artistId: 'artist-1' },
      { id: 'featured', title: 'Featured match', artistId: 'artist-2', artists: [{ id: 'artist-1', name: 'Low' }] },
    ])

    expect(fetchMock).toHaveBeenCalledTimes(2)
    const secondUrl = new URL(String(fetchMock.mock.calls[1][0]))
    expect(secondUrl.searchParams.get('songOffset')).toBe('500')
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

  it('falls back to an all-song scan when name search hides contributor tracks', async () => {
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

    await expect(subsonic.artistSongs(server, { id: 'artist-4', name: 'Writer' })).resolves.toEqual([
      {
        id: 'credited-song',
        title: 'Hidden Credit',
        contributors: [{ role: 'lyricist', artist: { id: 'artist-4', name: 'Writer' } }],
      },
    ])

    expect(new URL(String(fetchMock.mock.calls[0][0])).searchParams.get('query')).toBe('Writer')
    expect(new URL(String(fetchMock.mock.calls[1][0])).searchParams.get('query')).toBe('')
  })
})
