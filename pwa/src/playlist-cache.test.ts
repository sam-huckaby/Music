import 'fake-indexeddb/auto'
import { describe, expect, it } from 'vitest'
import { playlistFromCache, playablePlaylistSongs, playlistsForServer, readCachedPlaylists, storePlaylistDetail, storePlaylistList } from './playlist-cache'

describe('PWA playlist cache', () => {
  it('persists server-scoped metadata and ordered duplicate entries while removing deleted playlists', async () => {
    const server = 'playlist-cache-test-one'
    const otherServer = 'playlist-cache-test-two'
    const first = { id: 'first', name: 'Night Music', songCount: 3, readonly: false }
    const second = { id: 'second', name: 'Morning Music', songCount: 0, readonly: true }
    const song = { id: 'repeat', title: 'Repeat' }
    const missing = { id: 'missing', title: 'Not downloaded' }
    await storePlaylistList(server, [first, second])
    await storePlaylistList(otherServer, [{ ...first, name: 'Another user' }])
    await storePlaylistDetail(server, { ...first, entry: [song, missing, song] })

    let restored = await readCachedPlaylists()
    expect(playlistFromCache(restored, server, first.id)?.entry?.map((entry) => entry.id)).toEqual(['repeat', 'missing', 'repeat'])
    expect(playablePlaylistSongs(playlistFromCache(restored, server, first.id)!.entry!, (entry) => entry.id === 'repeat').map((entry) => entry.id)).toEqual(['repeat', 'repeat'])
    expect(playlistFromCache(restored, otherServer, first.id)).toBeUndefined()

    await storePlaylistList(server, [{ ...first, name: 'Renamed mix' }])
    restored = await readCachedPlaylists()
    expect(playlistsForServer(restored, server).map((playlist) => playlist.name)).toEqual(['Renamed mix'])
    expect(playlistFromCache(restored, server, first.id)?.entry).toEqual([song, missing, song])
    expect(playlistFromCache(restored, server, first.id)?.name).toBe('Renamed mix')
    expect(playlistsForServer(restored, otherServer)[0]?.name).toBe('Another user')

    await storePlaylistDetail(server, { ...second, entry: [] }, true)
    expect(playlistFromCache(await readCachedPlaylists(), server, second.id)).toBeUndefined()
    await storePlaylistList(server, [])
    expect(playlistsForServer(await readCachedPlaylists(), server)).toEqual([])
  })
})
