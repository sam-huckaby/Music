import { describe, expect, it } from 'vitest'
import { isDownwardSwipe } from './gesture'

describe('isDownwardSwipe', () => {
  const start = { x: 100, y: 100 }

  it('accepts a deliberate downward swipe', () => {
    expect(isDownwardSwipe(start, { x: 110, y: 175 })).toBe(true)
  })

  it('rejects short movements', () => {
    expect(isDownwardSwipe(start, { x: 100, y: 150 })).toBe(false)
  })

  it('rejects horizontal and upward gestures', () => {
    expect(isDownwardSwipe(start, { x: 180, y: 170 })).toBe(false)
    expect(isDownwardSwipe(start, { x: 100, y: 20 })).toBe(false)
  })
})
