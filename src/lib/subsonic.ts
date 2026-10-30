import { md5 } from 'js-md5'
import type {
  Album,
  AlbumDetail,
  AudiobookProgress,
  Artist,
  ArtistDetail,
  Genre,
  Playlist,
  PlaylistDetail,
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
  params: Record<string, string | number | boolean | string[] | number[] | undefined> = {},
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
    if (Array.isArray(value)) value.forEach((item) => query.append(key, String(item)))
    else if (value !== undefined) query.set(key, String(value))
  })

  return `${normalizeServerUrl(server.url)}/rest/${method}.view?${query}`
}

async function request(server: ServerProfile, method: string, params: Record<string, string | number | boolean | string[] | number[] | undefined> = {}, signal?: AbortSignal) {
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

function matchingAuthor(artist: Artist, authors: Artist[]) {
  const byId = authors.find((author) => author.id === artist.id)
  if (byId) return byId
  const matches = authors.filter((author) => author.name.trim().toLocaleLowerCase() === artist.name.trim().toLocaleLowerCase())
  return matches.length === 1 ? matches[0] : undefined
}

async function audiobookIds(server: ServerProfile, authorId: string, signal?: AbortSignal) {
  const ids = new Set<string>()
  const size = 40
  for (let offset = 0; offset < 2000; offset += size) {
    const response = await request(server, 'getAudiobookAuthor', { id: authorId, size, offset }, signal)
    const author = response.audiobookAuthor as { album?: Album[] } | undefined
    if (!author) throw new Error('The server returned an unexpected audiobook author.')
    const books = array(author.album)
    books.forEach((book) => ids.add(book.id))
    if (books.length < size) return ids
  }
  throw new Error('Audiobook author catalog is too large to classify safely.')
}

async function hasMusicCredits(server: ServerProfile, artist: Artist, bookIds: Set<string>, signal?: AbortSignal) {
  for (let offset = 0; offset < 2000; offset += ARTIST_SONG_PAGE_SIZE) {
    const response = await request(server, 'search3', {
      query: artist.name,
      artistCount: 0,
      albumCount: 0,
      songCount: ARTIST_SONG_PAGE_SIZE,
      songOffset: offset,
    }, signal)
    const result = response.searchResult3 as { song?: Song[] } | undefined
    if (!result) throw new Error('The server returned an unexpected song search.')
    const songs = array(result.song)
    if (songs.some((song) => songArtistRoles(song, artist.id).length > 0 && (!song.albumId || !bookIds.has(song.albumId)))) return true
    if (songs.length < ARTIST_SONG_PAGE_SIZE) return false
  }
  return true // Do not hide an artist when the credit search cannot be completed.
}

export async function filterMusicArtists(server: ServerProfile, artists: Artist[], signal?: AbortSignal) {
  if (!artists.length) return artists
  let authors: Artist[]
  try {
    const response = await request(server, 'getAudiobookAuthors', {}, signal)
    authors = array((response.audiobookAuthors as { author?: Artist[] } | undefined)?.author)
  } catch (error) {
    if (signal?.aborted) throw error
    return artists
  }
  const included: Artist[] = []
  for (let start = 0; start < artists.length; start += 4) {
    const batch = await Promise.all(artists.slice(start, start + 4).map(async (artist) => {
      const author = matchingAuthor(artist, authors)
      if (!author) return artist
      try {
        const [detail, bookIds] = await Promise.all([
          request(server, 'getArtist', { id: artist.id }, signal),
          audiobookIds(server, author.id, signal),
        ])
        if (!detail.artist) throw new Error('The server returned an unexpected artist.')
        const albums = array((detail.artist as ArtistDetail).album)
        if (albums.some((album) => !bookIds.has(album.id))) return artist
        return await hasMusicCredits(server, artist, bookIds, signal) ? artist : null
      } catch (error) {
        if (signal?.aborted) throw error
        return artist
      }
    }))
    included.push(...batch.filter((artist): artist is Artist => artist !== null))
  }
  return included
}

export const subsonic = {
  ping: (server: ServerProfile) => request(server, 'ping'),

  getGenres,
  getAlbumList2,
  getSongsByGenre,

  async getPlaylists(server: ServerProfile, signal?: AbortSignal): Promise<Playlist[]> {
    const data = await request(server, 'getPlaylists', {}, signal)
    return array((data.playlists as { playlist?: Playlist[] } | undefined)?.playlist)
  },

  async getPlaylist(server: ServerProfile, id: string, signal?: AbortSignal): Promise<PlaylistDetail> {
    const data = await request(server, 'getPlaylist', { id }, signal)
    if (!data.playlist) throw new Error('The server returned an unexpected playlist.')
    const playlist = data.playlist as PlaylistDetail
    return { ...playlist, entry: array(playlist.entry) }
  },

  async createPlaylist(server: ServerProfile, name: string, songIds: string[] = []): Promise<PlaylistDetail> {
    const data = await request(server, 'createPlaylist', { name, songId: songIds })
    if (!data.playlist) throw new Error('The server returned an unexpected playlist.')
    return data.playlist as PlaylistDetail
  },

  async updatePlaylist(server: ServerProfile, id: string, changes: { name?: string; songIdToAdd?: string[]; songIndexToRemove?: number[] }): Promise<void> {
    await request(server, 'updatePlaylist', { playlistId: id, ...changes })
  },

  async deletePlaylist(server: ServerProfile, id: string): Promise<void> {
    await request(server, 'deletePlaylist', { id })
  },

  async searchSongs(server: ServerProfile, query: string, signal?: AbortSignal): Promise<Song[]> {
    const data = await request(server, 'search3', { query, artistCount: 0, albumCount: 0, songCount: 50 }, signal)
    return array((data.searchResult3 as { song?: Song[] } | undefined)?.song)
  },

  async getAudiobooks(
    server: ServerProfile,
    type: 'recent' | 'newest' | 'alphabeticalByName' | 'byGenre',
    size = 20,
    offset = 0,
    genre?: string,
    signal?: AbortSignal,
  ): Promise<Album[]> {
    const data = await request(server, 'getAudiobooks', { type, size, offset, genre }, signal)
    return array((data.audiobooks as { album?: Album[] } | undefined)?.album)
  },

  async getAudiobookAuthors(server: ServerProfile, signal?: AbortSignal): Promise<Artist[]> {
    const data = await request(server, 'getAudiobookAuthors', {}, signal)
    return array((data.audiobookAuthors as { author?: Artist[] } | undefined)?.author)
  },

  async getAudiobookAuthor(
    server: ServerProfile,
    id: string,
    size = 40,
    offset = 0,
    signal?: AbortSignal,
  ): Promise<ArtistDetail> {
    const data = await request(server, 'getAudiobookAuthor', { id, size, offset }, signal)
    return data.audiobookAuthor as ArtistDetail
  },

  async getAudiobookGenres(server: ServerProfile, signal?: AbortSignal): Promise<Genre[]> {
    const data = await request(server, 'getAudiobookGenres', {}, signal)
    return array((data.audiobookGenres as { genre?: Genre[] } | undefined)?.genre)
  },

  async searchAudiobooks(
    server: ServerProfile,
    query: string,
    size = 20,
    offset = 0,
    signal?: AbortSignal,
  ): Promise<Album[]> {
    const data = await request(server, 'searchAudiobooks', { query, size, offset }, signal)
    return array((data.audiobooks as { album?: Album[] } | undefined)?.album)
  },

  async getAudiobook(server: ServerProfile, id: string, signal?: AbortSignal): Promise<AlbumDetail> {
    const data = await request(server, 'getAudiobook', { id }, signal)
    return data.audiobook as AlbumDetail
  },

  async getAudiobookProgress(server: ServerProfile, id: string, signal?: AbortSignal): Promise<AudiobookProgress> {
    const data = await request(server, 'getAudiobookProgress', { id }, signal)
    return data.audiobookProgress as AudiobookProgress
  },

  saveAudiobookProgress(
    server: ServerProfile,
    id: string,
    trackId: string,
    positionMs: number,
    completed: boolean,
  ) {
    return request(server, 'saveAudiobookProgress', {
      id,
      trackId,
      positionMs: Math.max(0, Math.round(positionMs)),
      completed,
    })
  },

  async artists(server: ServerProfile, signal?: AbortSignal): Promise<Artist[]> {
    const data = await request(server, 'getArtists', {}, signal)
    const indexes = (data.artists as { index?: Array<{ artist?: Artist[] }> } | undefined)?.index ?? []
    return indexes.flatMap((index) => array(index.artist))
  },

  async musicArtists(server: ServerProfile, signal?: AbortSignal): Promise<Artist[]> {
    return filterMusicArtists(server, await this.artists(server, signal), signal)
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
    const musicDirect = { ...direct, artist: await filterMusicArtists(server, direct.artist, signal) }
    let matches: Genre[]
    try {
      matches = rankMatchingGenres(await getGenres(server, signal), query)
    } catch (error) {
      if (signal?.aborted) throw error
      return musicDirect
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
    return mergeGenreResults(musicDirect, settled.flatMap((result) => result.status === 'fulfilled' ? [result.value] : []))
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
