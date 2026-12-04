import { describe, expect, it } from 'vitest'
import { audiobookNavigation, chapterPosition, navigationIndex } from './audiobookNavigation'
import type { AlbumDetail } from '../types'

describe('audiobook navigation', () => {
  it('combines embedded book markers and chapter files without creating virtual tracks', () => {
    const book = {
      id: 'collection', name: 'Collection', song: [
        { id: 'file', title: 'Part one', duration: 100 },
        { id: 'file2', title: 'Part two', duration: 40 },
      ],
      embeddedChapter: [
        { id: 'intro', trackId: 'file', title: 'Opening', startMs: 0, endMs: 1000 },
        { id: 'one', trackId: 'file', title: 'Chapter 1', startMs: 1000, endMs: 100000 },
      ],
      bookGroup: [{ id: 'book', trackId: 'file', title: 'Book One', startMs: 1000, endMs: 100000, chapterIds: ['one'] }],
    } as AlbumDetail
    const markers = audiobookNavigation(book)
    expect(markers).toHaveLength(3)
    expect(markers[1]).toMatchObject({ bookTitle: 'Book One', startMs: 1000, track: { id: 'file' } })
    expect(markers[2]).toMatchObject({ title: 'Part two', track: { id: 'file2' } })
    expect(navigationIndex(markers, 'file', 1500)).toBe(1)
    expect(navigationIndex(markers, 'file2', 1500)).toBe(2)
  })

  it('uses chapter-relative elapsed time and duration inside a long file', () => {
    expect(chapterPosition({ startMs: 120000, endMs: 300000 }, 150000, 600000))
      .toEqual({ startMs: 120000, durationMs: 180000, positionMs: 30000 })
    expect(chapterPosition({ startMs: 120000, endMs: 300000 }, 0, 600000).positionMs).toBe(0)
    expect(chapterPosition({ startMs: 120000, endMs: 300000 }, 400000, 600000).positionMs).toBe(180000)
  })

  it('supports chapter files, missing duration metadata, and end-of-file clamping', () => {
    expect(chapterPosition({ startMs: 0, endMs: 0 }, 10000, 60000))
      .toEqual({ startMs: 0, durationMs: 60000, positionMs: 10000 })
    expect(chapterPosition({ startMs: 120000, endMs: 300000 }, 150000, 0).durationMs).toBe(180000)
    expect(chapterPosition({ startMs: 120000, endMs: 300000 }, 150000, 240000).durationMs).toBe(120000)
    expect(chapterPosition(undefined, 0, 0)).toEqual({ startMs: 0, durationMs: 0, positionMs: 0 })
  })
})
