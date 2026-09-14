import { describe, expect, it, vi } from 'vitest'
import { createId } from './random'

describe('createId', () => {
  it('uses native randomUUID when the browser provides it', () => {
    const getRandomValues = vi.fn((values: Uint8Array) => values)
    const id = createId({ randomUUID: () => 'native-id', getRandomValues })

    expect(id).toBe('native-id')
    expect(getRandomValues).not.toHaveBeenCalled()
  })

  it('creates an RFC 4122 UUID when randomUUID is unavailable', () => {
    const id = createId({
      getRandomValues: (values) => {
        values.fill(0)
        return values
      },
    })

    expect(id).toBe('00000000-0000-4000-8000-000000000000')
  })
})
