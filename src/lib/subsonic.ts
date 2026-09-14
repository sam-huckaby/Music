import { md5 } from 'js-md5'
import type {
  Album,
  AlbumDetail,
  Artist,
  ArtistDetail,
  SearchResults,
  ServerProfile,
  Song,
} from '../types'

const API_VERSION = '1.16.1'
const CLIENT_NAME = 'music'
const ARTIST_SONG_PAGE_SIZE = 500
const MAX_ARTIST_SONG_PAGES = 200

interface SubsonicResponse {
  status: 'ok' | 'failed'
  version: string
  error?: { code: number; message: string }
  [key: string]: unknown
}

function salt() {
  const bytes = crypto.getRandomValues(new Uint8Array(8))
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
}

export function normalizeServerUrl(value: string) {
  return value.trim().replace(/\/+$/, '').replace(/\/rest$/, '')
}

export function buildSubsonicUrl(
  server: ServerProfile,
  method: string,
  params: Record<string, string | number | boolean | undefined> = {},
) {
  const requestSalt = salt()
  const query = new URLSearchParams({
    u: server.username,
    t: md5(`${server.password}${requestSalt}`),
    s: requestSalt,
    v: API_VERSION,
    c: CLIENT_NAME,
    f: 'json',
  })

  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined) query.set(key, String(value))
  })

  return `${normalizeServerUrl(server.url)}/rest/${method}.view?${query}`
}

async function request(server: ServerProfile, method: string, params = {}) {
  let response: Response
  try {
    response = await fetch(buildSubsonicUrl(server, method, params))
  } catch {
    throw new Error('Could not reach this server. Check its address and CORS settings.')
  }

  if (!response.ok) throw new Error(`Server returned HTTP ${response.status}`)
  const body = (await response.json()) as { 'subsonic-response'?: SubsonicResponse }
  const result = body['subsonic-response']
  if (!result) throw new Error('The server returned an unexpected response.')
  if (result.status !== 'ok') throw new Error(result.error?.message ?? 'Subsonic request failed.')
  return result
}

function array<T>(value: T[] | T | undefined): T[] {
  if (!value) return []
  return Array.isArray(value) ? value : [value]
}

export function songArtistRoles(song: Song, artistId: string) {
  const roles: string[] = []
  if (song.artistId === artistId) roles.push('Primary artist')
  if (song.artists?.some((artist) => artist.id === artistId) && song.artistId !== artistId) {
    roles.push('Track artist')
  }
  if (song.albumArtists?.some((artist) => artist.id === artistId)) roles.push('Album artist')
  song.contributors
    ?.filter((contributor) => contributor.artist.id === artistId)
    .forEach((contributor) => {
      const role = contributor.role.replace(/(^|\s)\S/g, (letter) => letter.toUpperCase())
      roles.push(contributor.subRole ? `${role} · ${contributor.subRole}` : role)
    })
  return Array.from(new Set(roles))
}

async function searchSongPages(server: ServerProfile, query: string, artistId: string) {
  const matches: Song[] = []
  let offset = 0
  let previousPage = ''

  for (let pageNumber = 0; pageNumber < MAX_ARTIST_SONG_PAGES; pageNumber += 1) {
    const data = await request(server, 'search3', {
      query,
      artistCount: 0,
      albumCount: 0,
      songCount: ARTIST_SONG_PAGE_SIZE,
      songOffset: offset,
    })
    const page = array((data.searchResult3 as { song?: Song[] } | undefined)?.song)
    const fingerprint = page.map((song) => song.id).join('|')
    if (fingerprint && fingerprint === previousPage) break
    previousPage = fingerprint
    matches.push(...page.filter((song) => songArtistRoles(song, artistId).length > 0))
    if (page.length < ARTIST_SONG_PAGE_SIZE) break
    offset += ARTIST_SONG_PAGE_SIZE
  }

  return matches
}

export const subsonic = {
  ping: (server: ServerProfile) => request(server, 'ping'),

  async artists(server: ServerProfile): Promise<Artist[]> {
    const data = await request(server, 'getArtists')
    const indexes = (data.artists as { index?: Array<{ artist?: Artist[] }> } | undefined)?.index ?? []
    return indexes.flatMap((index) => array(index.artist))
  },

  async artist(server: ServerProfile, id: string): Promise<ArtistDetail> {
    const data = await request(server, 'getArtist', { id })
    return data.artist as ArtistDetail
  },

  async artistSongs(server: ServerProfile, artist: Artist): Promise<Song[]> {
    let songs = await searchSongPages(server, artist.name, artist.id)
    if (!songs.length) songs = await searchSongPages(server, '', artist.id)
    return Array.from(new Map(songs.map((song) => [song.id, song])).values())
  },

  async albums(
    server: ServerProfile,
    type: 'recent' | 'newest' | 'alphabeticalByName',
    size = 20,
    offset = 0,
  ): Promise<Album[]> {
    const data = await request(server, 'getAlbumList2', { type, size, offset })
    return array((data.albumList2 as { album?: Album[] } | undefined)?.album)
  },

  async album(server: ServerProfile, id: string): Promise<AlbumDetail> {
    const data = await request(server, 'getAlbum', { id })
    return data.album as AlbumDetail
  },

  async search(server: ServerProfile, query: string, count = 20): Promise<SearchResults> {
    const data = await request(server, 'search3', {
      query,
      artistCount: count,
      albumCount: count,
      songCount: count,
    })
    const result = data.searchResult3 as
      | { artist?: Artist[]; album?: Album[]; song?: Song[] }
      | undefined
    return {
      artist: array(result?.artist),
      album: array(result?.album),
      song: array(result?.song),
    }
  },

  scrobble(server: ServerProfile, id: string, submission: boolean) {
    return request(server, 'scrobble', { id, submission })
  },
}

export function artworkUrl(server: ServerProfile, id: string | undefined, size = 320) {
  return id ? buildSubsonicUrl(server, 'getCoverArt', { id, size }) : ''
}

export function streamUrl(server: ServerProfile, song: Song, format?: 'mp3') {
  return buildSubsonicUrl(server, 'stream', {
    id: song.id,
    maxBitRate: server.maxBitRate,
    format,
  })
}
