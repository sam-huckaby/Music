import type { ServerProfile, Song } from '../../src/types'
import { musicSource } from './offline'

interface Entry {
  controller: AbortController
  url?: string
  loading: boolean
  attempts: number
  retry?: ReturnType<typeof setTimeout>
  source: string
}

/** Only encoded audio for the current song and its immediate neighbors is retained. */
export class AudioBuffer {
  private entries = new Map<string, Entry>()

  private key(server: ServerProfile, song: Song) {
    return JSON.stringify([server.id, server.url, server.username, server.password, server.maxBitRate, song.id])
  }

  sourceUrl = (server: ServerProfile, song: Song, format?: 'mp3') =>
    this.entries.get(this.key(server, song))?.url ?? musicSource(server, song, format)

  update = (server: ServerProfile, songs: Song[]) => {
    const wanted = new Set(songs.map((song) => this.key(server, song)))
    for (const [key, entry] of this.entries) {
      if (!wanted.has(key)) {
        this.release(entry)
        this.entries.delete(key)
      }
    }
    for (const song of songs) {
      const key = this.key(server, song)
      if (this.entries.has(key)) continue
      const entry: Entry = {
        controller: new AbortController(), loading: false, attempts: 0,
        source: musicSource(server, song, 'mp3'),
      }
      this.entries.set(key, entry)
      void this.load(entry)
    }
  }

  private async load(entry: Entry) {
    if (entry.controller.signal.aborted || entry.loading || entry.url) return
    entry.loading = true
    entry.attempts++
    try {
      const response = await fetch(entry.source, { signal: entry.controller.signal })
      // A partial response must never be mistaken for a complete offline song.
      if (response.status !== 200) throw new Error('Incomplete audio response')
      const blob = await response.blob()
      if (!blob.size) throw new Error('Empty audio response')
      if (entry.controller.signal.aborted) return
      entry.url = URL.createObjectURL(blob)
    } catch {
      // Streaming remains available when preloading fails. Retry briefly, and
      // try again after connectivity returns, without retaining obsolete work.
      if (!entry.controller.signal.aborted && entry.attempts < 3) {
        entry.retry = setTimeout(() => {
          entry.retry = undefined
          void this.load(entry)
        }, 2000 * entry.attempts)
      }
    } finally {
      entry.loading = false
    }
  }

  retry = () => {
    for (const entry of this.entries.values()) {
      if (entry.url || entry.loading) continue
      clearTimeout(entry.retry)
      entry.retry = undefined
      entry.attempts = 0
      void this.load(entry)
    }
  }

  private release(entry: Entry) {
    entry.controller.abort()
    clearTimeout(entry.retry)
    if (entry.url) URL.revokeObjectURL(entry.url)
    entry.url = undefined
  }

  clear = () => {
    for (const entry of this.entries.values()) this.release(entry)
    this.entries.clear()
  }
}
