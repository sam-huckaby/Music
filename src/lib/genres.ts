import type { Album, Genre, SearchResults, Song } from '../types'

const GENRE_COLORS = [
  '#9f4f55',
  '#ad6b3f',
  '#8a7939',
  '#4e7d5a',
  '#397b76',
  '#486e91',
  '#685d9b',
  '#8e527f',
]

const normalize = (value: string) => value.trim().toLocaleLowerCase()

export function genreInitials(name: string) {
  const words = name.match(/[\p{L}\p{N}]+/gu) ?? []
  return words.map((word) => Array.from(word)[0]).join('').toLocaleUpperCase() || '?'
}

export function genreColor(name: string) {
  let hash = 2166136261
  for (const character of name.normalize('NFKC').toLocaleLowerCase()) {
    hash ^= character.codePointAt(0) ?? 0
    hash = Math.imul(hash, 16777619)
  }
  return GENRE_COLORS[(hash >>> 0) % GENRE_COLORS.length]
}

export function sortGenres(genres: Genre[]) {
  return [...genres].sort((a, b) => a.value.localeCompare(b.value, undefined, { sensitivity: 'base' }))
}

export function pickHomeGenres(recentAlbums: Album[], genres: Genre[], limit = 16) {
  const byName = new Map(genres.map((genre) => [normalize(genre.value), genre]))
  const selected = new Map<string, Genre>()

  for (const album of recentAlbums) {
    const names = [album.genre, ...(album.genres?.map((genre) => genre.name) ?? [])]
    for (const name of names) {
      if (!name) continue
      const key = normalize(name)
      const genre = byName.get(key)
      if (genre && !selected.has(key)) selected.set(key, genre)
      if (selected.size === limit) return [...selected.values()]
    }
  }

  for (const genre of sortGenres(genres)) {
    const key = normalize(genre.value)
    if (!selected.has(key)) selected.set(key, genre)
    if (selected.size === limit) break
  }
  return [...selected.values()]
}

export function rankMatchingGenres(genres: Genre[], query: string, limit = 5) {
  const needle = normalize(query)
  if (!needle) return []
  return genres
    .map((genre) => {
      const name = normalize(genre.value)
      const rank = name === needle ? 0 : name.startsWith(needle) ? 1 : name.includes(needle) ? 2 : -1
      return { genre, rank }
    })
    .filter((match) => match.rank >= 0)
    .sort((a, b) => a.rank - b.rank || a.genre.value.localeCompare(b.genre.value, undefined, { sensitivity: 'base' }))
    .slice(0, limit)
    .map((match) => match.genre)
}

export function mergeGenreResults(
  direct: SearchResults,
  additions: Array<{ albums: Album[]; songs: Song[] }>,
): SearchResults {
  const albums = new Map(direct.album.map((album) => [album.id, album]))
  const songs = new Map(direct.song.map((song) => [song.id, song]))
  additions.forEach((result) => {
    result.albums.forEach((album) => albums.set(album.id, albums.get(album.id) ?? album))
    result.songs.forEach((song) => songs.set(song.id, songs.get(song.id) ?? song))
  })
  return { artist: direct.artist, album: [...albums.values()], song: [...songs.values()] }
}
