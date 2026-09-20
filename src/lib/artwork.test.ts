import { describe, expect, it } from 'vitest'
import { artworkRequestSize } from './artwork'

describe('artworkRequestSize', () => {
  it('preserves full-quality requests by default', () => {
    expect(artworkRequestSize(700, false)).toBe(700)
    expect(artworkRequestSize(128, false)).toBe(128)
  })

  it('halves large images without making small artwork unusable', () => {
    expect(artworkRequestSize(700, true)).toBe(350)
    expect(artworkRequestSize(512, true)).toBe(256)
    expect(artworkRequestSize(320, true)).toBe(160)
    expect(artworkRequestSize(128, true)).toBe(96)
  })
})
