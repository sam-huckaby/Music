// @vitest-environment node
import { readFileSync } from 'node:fs'
import { runInNewContext } from 'node:vm'
import { describe, expect, it } from 'vitest'
import { mediaPath, savedAlbums, serverKey, trackKey } from './offline'
import type { ServerProfile } from '../../src/types'

const server: ServerProfile = { id: 'one', name: 'Home', url: 'https://music.example/', username: 'listener', password: 'secret' }
const other = { ...server, id: 'two', username: 'another' }

describe('offline media storage', () => {
  it('scopes saved albums and songs by server and preserves only complete downloads', () => {
    const a = { id: 'a', title: 'First', albumId: 'album', track: 1 }
    const b = { id: 'b', title: 'Second', albumId: 'album', track: 2 }
    const c = { id: 'c', title: 'Unfinished', albumId: 'album', track: 3 }
    const album = { id: 'album', name: 'The album', artist: 'The artist' }
    const records = [
      { key: trackKey(server, b), server: serverKey(server), song: b, album, state: 'saved' as const, direct: false, fromAlbum: true, bytes: 10 },
      { key: trackKey(server, a), server: serverKey(server), song: a, album, state: 'saved' as const, direct: false, fromAlbum: true, bytes: 10 },
      { key: trackKey(server, c), server: serverKey(server), song: c, album, state: 'failed' as const, direct: false, fromAlbum: true, bytes: 0 },
    ]
    expect(savedAlbums(records, server)).toEqual([{ ...album, song: [a, b] }])
    expect(savedAlbums(records, other)).toEqual([])
    expect(trackKey(server, a)).not.toBe(trackKey(other, a))
    expect(mediaPath(trackKey(server, a))).not.toContain('secret')
  })

  it('retains artist IDs on downloaded albums, including records whose album metadata omitted one', () => {
    const song = { id: 'track', title: 'Track', artist: 'The band', artistId: 'band-id', albumId: 'album' }
    const album = { id: 'album', name: 'The album', artist: 'The band' }
    expect(savedAlbums([{ key: trackKey(server, song), server: serverKey(server), song, album,
      state: 'saved', direct: true, fromAlbum: false, bytes: 10 }], server)).toEqual([
      { ...album, artistId: 'band-id', song: [song] },
    ])
  })

  it('responds with seekable partial audio and a 416 for out-of-range seeks', async () => {
    const hooks = new Map<string, (event: { request: Request; respondWith: (response: Promise<Response>) => void }) => void>()
    const body = new Response(new Uint8Array([0, 1, 2, 3, 4, 5]), { headers: { 'Content-Type': 'audio/mpeg' } })
    const cache = { match: async () => body.clone(), put: async () => undefined }
    const source = readFileSync(new URL('../public/sw.js', import.meta.url), 'utf8')
    runInNewContext(source, {
      self: { location: { origin: 'https://music.example' }, addEventListener: (name: string, handler: (event: { request: Request; respondWith: (response: Promise<Response>) => void }) => void) => hooks.set(name, handler) },
      caches: { open: async () => cache }, URL, Response, fetch: async () => new Response('network'),
    })
    const fetchHandler = hooks.get('fetch')!
    const send = async (range: string) => {
      let result: Promise<Response> | undefined
      fetchHandler({ request: new Request('https://music.example/pwa/offline-media/key/song', { headers: { Range: range } }), respondWith: (response) => { result = response } })
      return result!
    }
    const portion = await send('bytes=2-4')
    expect(portion.status).toBe(206)
    expect(portion.headers.get('Content-Range')).toBe('bytes 2-4/6')
    expect([...new Uint8Array(await portion.arrayBuffer())]).toEqual([2, 3, 4])
    const invalid = await send('bytes=100-')
    expect(invalid.status).toBe(416)
    expect(invalid.headers.get('Content-Range')).toBe('bytes */6')
  })
})
