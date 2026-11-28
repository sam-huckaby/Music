import type { AlbumDetail, ServerProfile } from '../types'
import { subsonic } from './subsonic'

export function genreTracks(albums: AlbumDetail[]) {
  const compare = (a: string, b: string) => a.localeCompare(b, undefined, { sensitivity: 'base' })
  return [...albums].sort((a, b) => compare(a.name, b.name)
    || compare(a.artist ?? '', b.artist ?? '') || compare(a.id, b.id))
    .flatMap((album) => [...(album.song ?? [])].sort((a, b) =>
      (a.discNumber ?? 1) - (b.discNumber ?? 1) || (a.track ?? 0) - (b.track ?? 0)))
}

export async function loadGenreTracks(server: ServerProfile, genre: string, signal: AbortSignal) {
  const albums = new Map<string, AlbumDetail>()
  const size = 200
  for (let offset = 0; ; offset += size) {
    const page = await subsonic.getAlbumList2(server, 'byGenre', size, offset, genre, signal)
    page.forEach((album) => albums.set(album.id, album))
    if (page.length < size) break
  }
  const all = [...albums.values()]
  const details: AlbumDetail[] = []
  for (let start = 0; start < all.length; start += 4) {
    details.push(...await Promise.all(all.slice(start, start + 4)
      .map((album) => subsonic.album(server, album.id, signal))))
  }
  return genreTracks(details)
}
