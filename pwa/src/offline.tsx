/* oxlint-disable react/only-export-components */
import { md5 } from 'js-md5'
import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react'
import { artworkUrl, normalizeServerUrl, streamUrl } from '../../src/lib/subsonic'
import type { AlbumDetail, Playlist, PlaylistDetail, ServerProfile, Song } from '../../src/types'
import { playlistFromCache, playlistsForServer, readCachedPlaylists, storePlaylistDetail, storePlaylistList, type CachedPlaylist } from './playlist-cache'

export type DownloadState = 'queued' | 'downloading' | 'saved' | 'failed'
export interface DownloadedTrack {
  key: string
  server: string
  song: Song
  album: AlbumDetail
  state: DownloadState
  direct: boolean
  fromAlbum: boolean
  bytes: number
  error?: string
}

const DB_NAME = 'music-pwa-downloads-v1'
const MEDIA_CACHE = 'music-pwa-media-v1'
const ART_CACHE = 'music-pwa-art-v1'
const base = import.meta.env.BASE_URL
const saved = new Set<string>()
const active = new Map<string, AbortController>()

export function serverKey(server: ServerProfile) {
  return md5(`${normalizeServerUrl(server.url)}\0${server.username}`)
}

export function trackKey(server: ServerProfile, song: Song) {
  return `${serverKey(server)}:${song.id}`
}

export function mediaPath(key: string) {
  const [server, ...id] = key.split(':')
  return `${base}offline-media/${server}/${encodeURIComponent(id.join(':'))}`
}

export function coverPath(server: ServerProfile, id: string) {
  return `${base}offline-cover/${encodeURIComponent(server.username)}/${encodeURIComponent(id)}`
}

export function musicSource(server: ServerProfile, song: Song, format?: 'mp3') {
  const key = trackKey(server, song)
  return saved.has(key) ? mediaPath(key) : streamUrl(server, song, format)
}

function database(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, 1)
    request.onupgradeneeded = () => request.result.createObjectStore('tracks', { keyPath: 'key' })
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  })
}

async function records(): Promise<DownloadedTrack[]> {
  const db = await database()
  return new Promise((resolve, reject) => {
    const request = db.transaction('tracks', 'readonly').objectStore('tracks').getAll()
    request.onsuccess = () => { db.close(); resolve(request.result as DownloadedTrack[]) }
    request.onerror = () => { db.close(); reject(request.error) }
  })
}

async function persist(record: DownloadedTrack | string) {
  const db = await database()
  return new Promise<void>((resolve, reject) => {
    const tx = db.transaction('tracks', 'readwrite')
    if (typeof record === 'string') tx.objectStore('tracks').delete(record)
    else tx.objectStore('tracks').put(record)
    tx.oncomplete = () => { db.close(); resolve() }
    tx.onerror = () => { db.close(); reject(tx.error) }
  })
}

export function savedAlbums(tracks: DownloadedTrack[], server: ServerProfile): AlbumDetail[] {
  const albums = new Map<string, AlbumDetail>()
  for (const record of tracks) {
    if (record.server !== serverKey(server) || record.state !== 'saved') continue
    const album = albums.get(record.album.id) ?? { ...record.album, song: [] }
    if (!album.artistId && record.album.artistId) album.artistId = record.album.artistId
    if (!album.artistId && album.artist === record.song.artist && record.song.artistId) album.artistId = record.song.artistId
    album.song = [...(album.song ?? []), record.song].sort((a, b) => (a.track ?? 0) - (b.track ?? 0))
    albums.set(album.id, album)
  }
  return [...albums.values()].sort((a, b) => a.name.localeCompare(b.name))
}

interface OfflineContextValue {
  tracks: DownloadedTrack[]
  offline: boolean
  connected: boolean
  setOffline: (value: boolean) => void
  saveSong: (server: ServerProfile, song: Song, album?: AlbumDetail, fromAlbum?: boolean) => Promise<void>
  saveAlbum: (server: ServerProfile, album: AlbumDetail) => Promise<void>
  removeSong: (server: ServerProfile, song: Song) => Promise<void>
  removeAlbum: (server: ServerProfile, album: AlbumDetail) => Promise<void>
  clear: (server: ServerProfile) => Promise<void>
  state: (server: ServerProfile, song: Song) => DownloadState | undefined
  albums: (server: ServerProfile) => AlbumDetail[]
  playlists: (server: ServerProfile) => Playlist[]
  playlist: (server: ServerProfile, id: string) => PlaylistDetail | undefined
  cachePlaylists: (server: ServerProfile, playlists: Playlist[]) => Promise<void>
  cachePlaylist: (server: ServerProfile, playlist: PlaylistDetail, listedOnly?: boolean) => Promise<void>
}

const OfflineContext = createContext<OfflineContextValue | null>(null)

export function OfflineProvider({ children }: { children: ReactNode }) {
  const [tracks, setTracks] = useState<DownloadedTrack[]>([])
  const [playlistRecords, setPlaylistRecords] = useState<CachedPlaylist[]>([])
  const [ready, setReady] = useState(false)
  const [offline, setOffline] = useState(false)
  const [connected, setConnected] = useState(() => navigator.onLine)

  useEffect(() => {
    const online = () => setConnected(true)
    const disconnected = () => setConnected(false)
    window.addEventListener('online', online)
    window.addEventListener('offline', disconnected)
    return () => { window.removeEventListener('online', online); window.removeEventListener('offline', disconnected) }
  }, [])

  useEffect(() => {
    void Promise.all([records().catch(() => []), readCachedPlaylists().catch(() => [])]).then(async ([items, playlists]) => {
      setPlaylistRecords(playlists)
      const cache = await caches.open(MEDIA_CACHE)
      const verified: DownloadedTrack[] = []
      for (const item of items) {
        if (item.state === 'saved' && !(await cache.match(mediaPath(item.key)))) {
          item.state = 'failed'
          item.error = 'Downloaded file is missing.'
          await persist(item)
        } else if (item.state === 'downloading' || item.state === 'queued') {
          item.state = 'failed'
          item.error = 'Download interrupted. Retry when connected.'
          await persist(item)
        }
        if (item.state === 'saved') saved.add(item.key)
        verified.push(item)
      }
      setTracks(verified)
      setReady(true)
    }).catch(() => setReady(true))
  }, [])

  const upsert = async (record: DownloadedTrack) => {
    await persist(record)
    setTracks((all) => [...all.filter((item) => item.key !== record.key), record])
  }

  const saveSong = async (server: ServerProfile, song: Song, album?: AlbumDetail, fromAlbum = false) => {
    const key = trackKey(server, song)
    const existing = tracks.find((item) => item.key === key)
    const metadata = album ?? { id: song.albumId ?? `song:${song.id}`, name: song.album ?? song.title, artist: song.artist, artistId: song.artistId, coverArt: song.coverArt }
    const albumMetadata = { ...metadata, artistId: metadata.artistId ??
      (metadata.artist === song.artist ? song.artistId : undefined), song: undefined }
    const record: DownloadedTrack = {
      key, server: serverKey(server), song, album: albumMetadata, state: existing?.state === 'saved' ? 'saved' : 'queued',
      direct: !fromAlbum || existing?.direct === true, fromAlbum: fromAlbum || existing?.fromAlbum === true,
      bytes: existing?.bytes ?? 0,
    }
    if (record.state === 'saved') { await upsert(record); return }
    if (active.has(key)) return
    await upsert(record)
    const controller = new AbortController()
    active.set(key, controller)
    try {
      if (offline) throw new Error('Reconnect to download music.')
      if (new URL(normalizeServerUrl(server.url)).origin !== location.origin) throw new Error('Downloads require the same HTTPS origin as Navidrome.')
      if (!navigator.serviceWorker?.controller) throw new Error('Offline support is not ready. Reload the PWA and retry.')
      await upsert({ ...record, state: 'downloading' })
      const response = await fetch(streamUrl(server, song, 'mp3'), { signal: controller.signal })
      if (!response.ok) throw new Error(`Server returned HTTP ${response.status}.`)
      if (navigator.storage?.estimate) {
        const estimate = await navigator.storage.estimate().catch(() => undefined)
        const length = Number(response.headers.get('Content-Length'))
        if (estimate?.quota && length > 0 && length > estimate.quota - (estimate.usage ?? 0)) throw new Error('Not enough browser storage for this song.')
      }
      const blob = await response.blob()
      if (!blob.size) throw new Error('The server returned an empty audio file.')
      if (controller.signal.aborted) return
      const cache = await caches.open(MEDIA_CACHE)
      await cache.put(mediaPath(key), new Response(blob, { headers: { 'Content-Type': 'audio/mpeg', 'Accept-Ranges': 'bytes' } }))
      if (controller.signal.aborted) { await cache.delete(mediaPath(key)); return }
      saved.add(key)
      await upsert({ ...record, state: 'saved', bytes: blob.size })
      const art = song.coverArt ?? album?.coverArt ?? song.albumId
      if (art) {
        try {
          const image = await fetch(artworkUrl(server, art, 512))
          if (image.ok) await (await caches.open(ART_CACHE)).put(coverPath(server, art), image)
        } catch { /* Audio remains available even when artwork is not. */ }
      }
    } catch (reason) {
      if (!controller.signal.aborted) await upsert({ ...record, state: 'failed', error: reason instanceof Error ? reason.message : 'Download failed.' })
    } finally { active.delete(key) }
  }

  const saveAlbum = async (server: ServerProfile, album: AlbumDetail) => {
    for (const song of album.song ?? []) await saveSong(server, song, album, true)
  }

  const removeRecord = async (record: DownloadedTrack) => {
    active.get(record.key)?.abort()
    active.delete(record.key)
    saved.delete(record.key)
    await (await caches.open(MEDIA_CACHE)).delete(mediaPath(record.key))
    await persist(record.key)
    setTracks((all) => all.filter((item) => item.key !== record.key))
  }

  const removeSong = async (server: ServerProfile, song: Song) => {
    const record = tracks.find((item) => item.key === trackKey(server, song))
    if (!record) return
    if (record.fromAlbum) await upsert({ ...record, direct: false })
    else await removeRecord(record)
  }

  const removeAlbum = async (server: ServerProfile, album: AlbumDetail) => {
    for (const song of album.song ?? []) {
      const record = tracks.find((item) => item.key === trackKey(server, song))
      if (!record?.fromAlbum) continue
      if (record.direct) await upsert({ ...record, fromAlbum: false })
      else await removeRecord(record)
    }
  }

  const clear = async (server: ServerProfile) => {
    for (const item of tracks.filter((record) => record.server === serverKey(server))) await removeRecord(item)
    const cache = await caches.open(ART_CACHE)
    for (const request of await cache.keys()) {
      if (new URL(request.url).pathname.includes(`/offline-cover/${encodeURIComponent(server.username)}/`)) await cache.delete(request)
    }
  }

  const state = useCallback((server: ServerProfile, song: Song) => tracks.find((item) => item.key === trackKey(server, song))?.state, [tracks])
  const albums = useCallback((server: ServerProfile) => savedAlbums(tracks, server), [tracks])
  const playlists = useCallback((server: ServerProfile) => playlistsForServer(playlistRecords, serverKey(server)), [playlistRecords])
  const playlist = useCallback((server: ServerProfile, id: string) => playlistFromCache(playlistRecords, serverKey(server), id), [playlistRecords])
  const cachePlaylists = useCallback(async (server: ServerProfile, values: Playlist[]) => {
    const key = serverKey(server)
    const stored = await storePlaylistList(key, values)
    setPlaylistRecords((all) => [...all.filter((item) => item.server !== key), ...stored])
  }, [])
  const cachePlaylist = useCallback(async (server: ServerProfile, detail: PlaylistDetail, listedOnly = false) => {
    const stored = await storePlaylistDetail(serverKey(server), detail, listedOnly)
    if (stored) setPlaylistRecords((all) => [...all.filter((item) => item.key !== stored.key), stored])
  }, [])

  if (!ready) return null
  return <OfflineContext.Provider value={{ tracks, offline, connected, setOffline, saveSong, saveAlbum, removeSong, removeAlbum, clear, state, albums, playlists, playlist, cachePlaylists, cachePlaylist }}>{children}</OfflineContext.Provider>
}

export function useOffline() {
  const context = useContext(OfflineContext)
  if (!context) throw new Error('useOffline must be used inside OfflineProvider')
  return context
}
