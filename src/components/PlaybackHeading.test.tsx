import { act, cleanup, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { MarqueeTitle, SystemTime } from './PlaybackHeading'

afterEach(() => {
  cleanup()
  vi.useRealTimers()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('playback clock', () => {
  it('updates on the minute boundary while paused and releases its timers', () => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-12-09T10:15:45'))
    const { container, unmount } = render(<SystemTime className="audiobook-clock" />)
    const clock = container.querySelector('time')!
    expect(clock).toHaveClass('audiobook-clock')
    expect(clock.textContent).toContain('10:15')
    act(() => { vi.advanceTimersByTime(15_000) })
    expect(clock.textContent).toContain('10:16')
    act(() => { vi.advanceTimersByTime(60_000) })
    expect(clock.textContent).toContain('10:17')
    expect(clock.dateTime).toBe(new Date().toISOString())
    unmount()
    expect(vi.getTimerCount()).toBe(0)
  })

  it('clears the initial timeout when closed before the next minute', () => {
    vi.useFakeTimers()
    const { unmount } = render(<SystemTime />)
    unmount()
    expect(vi.getTimerCount()).toBe(0)
  })
})

describe('playback title', () => {
  it('only scrolls overflowing titles and remeasures when resized', () => {
    let viewportWidth = 200
    vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockImplementation(() => viewportWidth)
    vi.spyOn(HTMLElement.prototype, 'scrollWidth', 'get').mockReturnValue(400)
    let resize = () => {}
    const disconnect = vi.fn()
    vi.stubGlobal('ResizeObserver', class {
      constructor(callback: () => void) { resize = callback }
      observe() {}
      disconnect = disconnect
    })
    const { unmount } = render(<MarqueeTitle title="A very long audiobook title" />)
    const heading = screen.getByRole('heading', { name: 'A very long audiobook title' })
    expect(heading).toHaveClass('is-overflowing')
    expect(heading.querySelector('[aria-hidden="true"]')).toHaveTextContent('A very long audiobook title')
    viewportWidth = 500
    act(() => resize())
    expect(heading).not.toHaveClass('is-overflowing')
    expect(heading.querySelector('[aria-hidden="true"]')).toBeNull()
    unmount()
    expect(disconnect).toHaveBeenCalled()
  })

  it('remeasures when the book changes without requiring ResizeObserver', () => {
    vi.stubGlobal('ResizeObserver', undefined)
    vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockReturnValue(200)
    vi.spyOn(HTMLElement.prototype, 'scrollWidth', 'get').mockImplementation(function (this: HTMLElement) {
      return this.textContent === 'Short' ? 100 : 500
    })
    const { rerender } = render(<MarqueeTitle title="Short" />)
    expect(screen.getByRole('heading')).not.toHaveClass('is-overflowing')
    rerender(<MarqueeTitle title="A much longer book title" />)
    expect(screen.getByRole('heading')).toHaveClass('is-overflowing')
  })
})
