import { describe, expect, it } from 'vitest'
import { isDownwardSwipe, isLeftSwipe } from './gesture'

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

describe('isLeftSwipe', () => {
  const start = { x: 150, y: 100 }

  it('accepts a deliberate left swipe', () => {
    expect(isLeftSwipe(start, { x: 70, y: 105 })).toBe(true)
  })

  it('rejects short, vertical, and rightward movements', () => {
    expect(isLeftSwipe(start, { x: 90, y: 100 })).toBe(false)
    expect(isLeftSwipe(start, { x: 70, y: 180 })).toBe(false)
    expect(isLeftSwipe(start, { x: 230, y: 100 })).toBe(false)
  })
})
