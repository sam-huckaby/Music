import { md5 } from 'js-md5'
import type {
  Album,
  AlbumDetail,
  Artist,
  ArtistDetail,
  Genre,
  SearchResults,
  ServerProfile,
  Song,
} from '../types'
import { mergeGenreResults, rankMatchingGenres } from './genres'

const API_VERSION = '1.16.1'
const CLIENT_NAME = 'music'
export const ARTIST_SONG_PAGE_SIZE = 250

export interface ArtistSongCursor {
  query: string
  offset: number
  broad: boolean
}

export interface ArtistSongPage {
  songs: Song[]
  scanned: number
  cursor: ArtistSongCursor
}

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

async function request(server: ServerProfile, method: string, params = {}, signal?: AbortSignal) {
  let response: Response
  try {
    response = await fetch(buildSubsonicUrl(server, method, params), { signal })
  } catch (reason) {
    if (signal?.aborted) throw reason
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

async function getGenres(server: ServerProfile, signal?: AbortSignal): Promise<Genre[]> {
  const data = await request(server, 'getGenres', {}, signal)
  return array((data.genres as { genre?: Genre[] } | undefined)?.genre)
}

async function getAlbumList2(
  server: ServerProfile,
  type: 'recent' | 'newest' | 'alphabeticalByName' | 'byGenre',
  size = 20,
  offset = 0,
  genre?: string,
  signal?: AbortSignal,
): Promise<Album[]> {
  const data = await request(server, 'getAlbumList2', { type, size, offset, genre }, signal)
  return array((data.albumList2 as { album?: Album[] } | undefined)?.album)
}

async function getSongsByGenre(
  server: ServerProfile,
  genre: string,
  count = 20,
  offset = 0,
  signal?: AbortSignal,
): Promise<Song[]> {
  const data = await request(server, 'getSongsByGenre', { genre, count, offset }, signal)
  return array((data.songsByGenre as { song?: Song[] } | undefined)?.song)
}

async function search(server: ServerProfile, query: string, count = 20, signal?: AbortSignal): Promise<SearchResults> {
  const data = await request(server, 'search3', {
    query,
    artistCount: count,
    albumCount: count,
    songCount: count,
  }, signal)
  const result = data.searchResult3 as
    | { artist?: Artist[]; album?: Album[]; song?: Song[] }
    | undefined
  return {
    artist: array(result?.artist),
    album: array(result?.album),
    song: array(result?.song),
  }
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

export const subsonic = {
  ping: (server: ServerProfile) => request(server, 'ping'),

  getGenres,
  getAlbumList2,
  getSongsByGenre,

  async artists(server: ServerProfile, signal?: AbortSignal): Promise<Artist[]> {
    const data = await request(server, 'getArtists', {}, signal)
    const indexes = (data.artists as { index?: Array<{ artist?: Artist[] }> } | undefined)?.index ?? []
    return indexes.flatMap((index) => array(index.artist))
  },

  async artist(server: ServerProfile, id: string, signal?: AbortSignal): Promise<ArtistDetail> {
    const data = await request(server, 'getArtist', { id }, signal)
    return data.artist as ArtistDetail
  },

  async artistSongPage(
    server: ServerProfile,
    artistId: string,
    cursor: ArtistSongCursor,
    signal?: AbortSignal,
  ): Promise<ArtistSongPage> {
    const data = await request(server, 'search3', {
      query: cursor.query,
      artistCount: 0,
      albumCount: 0,
      songCount: ARTIST_SONG_PAGE_SIZE,
      songOffset: cursor.offset,
    }, signal)
    const page = array((data.searchResult3 as { song?: Song[] } | undefined)?.song)
    return {
      songs: page.filter((song) => songArtistRoles(song, artistId).length > 0),
      scanned: page.length,
      cursor,
    }
  },

  async album(server: ServerProfile, id: string, signal?: AbortSignal): Promise<AlbumDetail> {
    const data = await request(server, 'getAlbum', { id }, signal)
    return data.album as AlbumDetail
  },

  search,

  async searchWithGenres(server: ServerProfile, query: string, count = 20, signal?: AbortSignal): Promise<SearchResults> {
    const direct = await search(server, query, count, signal)
    let matches: Genre[]
    try {
      matches = rankMatchingGenres(await getGenres(server, signal), query)
    } catch (error) {
      if (signal?.aborted) throw error
      return direct
    }

    const requests = matches.map(async (genre) => {
      const [albums, songs] = await Promise.all([
        getAlbumList2(server, 'byGenre', count, 0, genre.value, signal),
        getSongsByGenre(server, genre.value, count, 0, signal),
      ])
      return { albums, songs }
    })
    const settled = await Promise.allSettled(requests)
    if (signal?.aborted) throw new DOMException('Cancelled', 'AbortError')
    return mergeGenreResults(direct, settled.flatMap((result) => result.status === 'fulfilled' ? [result.value] : []))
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
