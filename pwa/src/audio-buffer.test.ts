import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AudioBuffer } from './audio-buffer'
import type { ServerProfile, Song } from '../../src/types'

vi.mock('./offline', () => ({
  musicSource: (server: ServerProfile, song: Song, format?: string) =>
    `https://music.test/${server.id}/${song.id}?format=${format ?? 'original'}`,
}))

const server: ServerProfile = { id: 's', name: 'S', url: 'https://music.test', username: 'u', password: 'p' }
const songs = Array.from({ length: 8 }, (_, i) => ({ id: String(i), title: `Song ${i}` }))
const settle = async () => { for (let i = 0; i < 10; i++) await Promise.resolve() }
let buffer: AudioBuffer
let nextUrl: number

beforeEach(() => {
  buffer = new AudioBuffer()
  nextUrl = 0
  vi.stubGlobal('fetch', vi.fn().mockImplementation(async () => new Response(new Blob(['audio'], { type: 'audio/mpeg' }))))
  vi.spyOn(URL, 'createObjectURL').mockImplementation(() => `blob:audio-${nextUrl++}`)
  vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
})
afterEach(() => {
  buffer.clear()
  vi.useRealTimers()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('PWA audio buffer', () => {
  it('returns the stream immediately and only exposes a Blob after its full body loads', async () => {
    let finish!: (blob: Blob) => void
    vi.mocked(fetch).mockResolvedValue({
      status: 200, blob: () => new Promise<Blob>((resolve) => { finish = resolve }),
    } as Response)
    buffer.update(server, [songs[0]])
    expect(buffer.sourceUrl(server, songs[0])).toContain('format=original')
    expect(URL.createObjectURL).not.toHaveBeenCalled()
    await settle()
    finish(new Blob(['complete audio']))
    await settle()
    expect(buffer.sourceUrl(server, songs[0])).toBe('blob:audio-0')
  })

  it('retains only current, next, and one previous song, revoking older audio exactly once', async () => {
    buffer.update(server, [songs[0], songs[1]])
    await settle()
    const first = buffer.sourceUrl(server, songs[0])
    const second = buffer.sourceUrl(server, songs[1])
    buffer.update(server, [songs[1], songs[2], songs[0]])
    await settle()
    expect(fetch).toHaveBeenCalledTimes(3)
    expect(buffer.sourceUrl(server, songs[0])).toBe(first)
    expect(buffer.sourceUrl(server, songs[1])).toBe(second)
    buffer.update(server, [songs[2], songs[3], songs[1]])
    await settle()
    expect(URL.revokeObjectURL).toHaveBeenCalledWith(first)
    expect(buffer.sourceUrl(server, songs[0])).not.toMatch(/^blob:/)
    buffer.clear()
    expect(URL.revokeObjectURL).toHaveBeenCalledTimes(4)
    buffer.clear()
    expect(URL.revokeObjectURL).toHaveBeenCalledTimes(4)
  })

  it('preloads the earlier neighbor when navigating back and streams on rapid back navigation', async () => {
    buffer.update(server, [songs[3], songs[4], songs[2]])
    await settle()
    const previous = buffer.sourceUrl(server, songs[2])
    buffer.update(server, [songs[2], songs[3], songs[1]])
    expect(buffer.sourceUrl(server, songs[2])).toBe(previous)
    expect(fetch).toHaveBeenLastCalledWith(expect.stringContaining('/1?format=mp3'), expect.anything())
    // Before the newly requested earlier track has completed it stays streamable.
    expect(buffer.sourceUrl(server, songs[1])).not.toMatch(/^blob:/)
    buffer.update(server, [songs[1], songs[2], songs[0]])
    await settle()
    expect(buffer.sourceUrl(server, songs[0])).toMatch(/^blob:/)
  })

  it('aborts obsolete fetches and ignores late responses after shuffle, clear, or server changes', async () => {
    const finishes: Array<(response: Response) => void> = []
    vi.mocked(fetch).mockImplementation(() => new Promise((resolve) => finishes.push(resolve)))
    buffer.update(server, [songs[0], songs[1]])
    const firstSignal = vi.mocked(fetch).mock.calls[1][1]?.signal
    buffer.update(server, [songs[0], songs[5]])
    expect(firstSignal?.aborted).toBe(true)
    finishes[1](new Response('late audio'))
    await settle()
    expect(URL.createObjectURL).not.toHaveBeenCalled()
    const calls = vi.mocked(fetch).mock.calls.slice()
    buffer.update({ ...server, id: 'other' }, [songs[0]])
    for (const call of calls) expect(call[1]?.signal?.aborted).toBe(true)
    buffer.clear()
    finishes.forEach((finish) => finish(new Response('late audio')))
    await settle()
    expect(URL.createObjectURL).not.toHaveBeenCalled()
  })

  it('deduplicates repeated songs without leaking URLs', async () => {
    buffer.update(server, [songs[0], songs[0], songs[0]])
    await settle()
    expect(fetch).toHaveBeenCalledTimes(1)
    buffer.update(server, [songs[0]])
    expect(URL.revokeObjectURL).not.toHaveBeenCalled()
  })

  it('retries failures without caching partial or empty audio and cancels retry timers on clear', async () => {
    vi.useFakeTimers()
    vi.mocked(fetch).mockResolvedValueOnce(new Response('partial', { status: 206 }))
      .mockResolvedValueOnce(new Response(''))
      .mockResolvedValueOnce(new Response('complete'))
    buffer.update(server, [songs[0]])
    await settle()
    expect(URL.createObjectURL).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(2000)
    expect(URL.createObjectURL).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(4000)
    expect(buffer.sourceUrl(server, songs[0])).toMatch(/^blob:/)
    vi.mocked(fetch).mockRejectedValue(new Error('offline'))
    buffer.update(server, [songs[1]])
    await settle()
    const count = vi.mocked(fetch).mock.calls.length
    buffer.clear()
    await vi.advanceTimersByTimeAsync(20000)
    expect(fetch).toHaveBeenCalledTimes(count)
  })

  it('retries on reconnection and releases all resources when stopped', async () => {
    vi.useFakeTimers()
    vi.mocked(fetch).mockRejectedValue(new Error('offline'))
    buffer.update(server, [songs[0]])
    await settle()
    await vi.advanceTimersByTimeAsync(6000)
    expect(fetch).toHaveBeenCalledTimes(3)
    vi.mocked(fetch).mockResolvedValue(new Response('audio'))
    buffer.retry()
    await settle()
    expect(buffer.sourceUrl(server, songs[0])).toMatch(/^blob:/)
    buffer.clear()
    expect(URL.revokeObjectURL).toHaveBeenCalledTimes(1)
  })
})
