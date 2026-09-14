import { describe, expect, it } from 'vitest'
import { formatReleaseDate } from './format'

describe('formatReleaseDate', () => {
  it('formats complete release dates', () => {
    expect(formatReleaseDate({ year: 2001, month: 3, day: 10 }, 1999)).toBe('March 10, 2001')
  })

  it('formats partial release dates without inventing a day', () => {
    expect(formatReleaseDate({ year: 2001, month: 3 }, undefined)).toBe('March 2001')
    expect(formatReleaseDate({ year: 2001 }, undefined)).toBe('2001')
  })

  it('falls back when Navidrome returns an empty release date object', () => {
    expect(formatReleaseDate({}, 1999)).toBe('1999')
  })

  it('returns no label when neither date source is usable', () => {
    expect(formatReleaseDate(undefined, undefined)).toBe('')
    expect(formatReleaseDate({}, 0)).toBe('')
  })
})
