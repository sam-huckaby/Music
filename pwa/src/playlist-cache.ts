import type { Playlist, PlaylistDetail, Song } from '../../src/types'

const DB_NAME = 'music-pwa-playlists-v1'

export interface CachedPlaylist {
  key: string
  server: string
  playlist: Playlist
  detail?: PlaylistDetail
}

function database(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, 1)
    request.onupgradeneeded = () => request.result.createObjectStore('playlists', { keyPath: 'key' })
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  })
}

export async function readCachedPlaylists(): Promise<CachedPlaylist[]> {
  const db = await database()
  return new Promise((resolve, reject) => {
    const request = db.transaction('playlists', 'readonly').objectStore('playlists').getAll()
    request.onsuccess = () => { db.close(); resolve(request.result as CachedPlaylist[]) }
    request.onerror = () => { db.close(); reject(request.error) }
  })
}

export async function storePlaylistList(server: string, playlists: Playlist[]): Promise<CachedPlaylist[]> {
  const db = await database()
  return new Promise((resolve, reject) => {
    const tx = db.transaction('playlists', 'readwrite')
    const store = tx.objectStore('playlists')
    const request = store.getAll()
    let current: CachedPlaylist[] = []
    request.onsuccess = () => {
      const existing = (request.result as CachedPlaylist[]).filter((item) => item.server === server)
      const byId = new Map(existing.map((item) => [item.playlist.id, item]))
      const ids = new Set(playlists.map((playlist) => playlist.id))
      for (const item of existing) if (!ids.has(item.playlist.id)) store.delete(item.key)
      current = playlists.map((playlist) => {
        const key = `${server}:${playlist.id}`
        const detail = byId.get(playlist.id)?.detail
        const record: CachedPlaylist = { key, server, playlist, ...(detail && { detail }) }
        store.put(record)
        return record
      })
    }
    tx.oncomplete = () => { db.close(); resolve(current) }
    tx.onerror = () => { db.close(); reject(tx.error) }
  })
}

export async function storePlaylistDetail(server: string, detail: PlaylistDetail, listedOnly = false): Promise<CachedPlaylist | undefined> {
  const db = await database()
  return new Promise((resolve, reject) => {
    const tx = db.transaction('playlists', 'readwrite')
    const store = tx.objectStore('playlists')
    const key = `${server}:${detail.id}`
    const request = store.get(key)
    let record: CachedPlaylist | undefined
    request.onsuccess = () => {
      const previous = request.result as CachedPlaylist | undefined
      if (!previous && listedOnly) return
      const { entry: _entry, ...metadata } = detail
      record = { key, server, playlist: { ...previous?.playlist, ...metadata }, detail: { ...detail, entry: detail.entry ?? [] } }
      store.put(record)
    }
    tx.oncomplete = () => { db.close(); resolve(record) }
    tx.onerror = () => { db.close(); reject(tx.error) }
  })
}

export function playlistsForServer(items: CachedPlaylist[], server: string): Playlist[] {
  return items.filter((item) => item.server === server).map((item) => item.playlist).sort((a, b) => a.name.localeCompare(b.name))
}

export function playlistFromCache(items: CachedPlaylist[], server: string, id: string): PlaylistDetail | undefined {
  const item = items.find((record) => record.server === server && record.playlist.id === id)
  return item?.detail && { ...item.detail, ...item.playlist, entry: item.detail.entry ?? [] }
}

export function playablePlaylistSongs(songs: Song[], isSaved: (song: Song) => boolean): Song[] {
  return songs.filter(isSaved)
}
