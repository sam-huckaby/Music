import { describe, expect, it } from 'vitest'
import { resolveDuration } from './playback'

describe('resolveDuration', () => {
  it('uses a valid duration reported by the audio element', () => {
    expect(resolveDuration(241.5, 240)).toBe(241.5)
  })

  it('falls back to the catalog duration for live transcoded streams', () => {
    expect(resolveDuration(Infinity, 240)).toBe(240)
    expect(resolveDuration(Number.NaN, 240)).toBe(240)
    expect(resolveDuration(0, 240)).toBe(240)
  })

  it('returns zero when neither duration is usable', () => {
    expect(resolveDuration(Infinity)).toBe(0)
    expect(resolveDuration(Number.NaN, 0)).toBe(0)
  })
})
