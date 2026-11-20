import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PreferencesProvider } from '../context/PreferencesContext'
import { ServerProvider } from '../context/ServerContext'
import { Visualization } from './Visualization'

function mount(coverArt?: string) {
  return render(<PreferencesProvider><ServerProvider>
    <Visualization coverArt={coverArt} alt="Album cover" onClose={vi.fn()} />
  </ServerProvider></PreferencesProvider>)
}

beforeEach(() => {
  localStorage.clear()
  vi.useFakeTimers()
  vi.setSystemTime(new Date('2026-11-12T21:58:20'))
})

afterEach(() => {
  cleanup()
  vi.useRealTimers()
})

describe('visualization time', () => {
  it('shows live time without a date or AM/PM over the visualization', () => {
    const { container } = mount()
    const clock = container.querySelector('time.visualization-time')!
    expect(clock.textContent).toMatch(/^\d{1,2}:\d{2}$/)
    const before = clock.textContent
    act(() => vi.advanceTimersByTime(40_000))
    expect(clock.textContent).not.toBe(before)
  })

  it('toggles the clock without closing the visual and remembers the choice', () => {
    const first = mount()
    fireEvent.click(screen.getByRole('button', { name: 'Visualization settings' }))
    fireEvent.click(screen.getByRole('checkbox', { name: 'Show time' }))
    expect(first.container.querySelector('.visualization-time')).toBeNull()
    expect(screen.getByRole('dialog', { name: 'Fullscreen visualization' })).toBeInTheDocument()
    expect(JSON.parse(localStorage.getItem('music-device-preferences-v1')!).visualizationShowTime).toBe(false)
    first.unmount()
    const second = mount()
    expect(second.container.querySelector('.visualization-time')).toBeNull()
  })

  it('keeps time above a loaded cover in Fill and Fit and remembers Fit across visual modes', () => {
    localStorage.setItem('music-servers-v1', JSON.stringify({
      profiles: [{ id: 'home', name: 'Home', url: 'https://music.example', username: 'user', password: 'password' }],
      activeId: 'home',
    }))
    const first = mount('cover-1')
    const cover = screen.getByRole('img', { name: 'Album cover' })
    expect(cover).toHaveClass('visualization-media--fill')
    expect(first.container.querySelector('.visualization-time')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Visualization settings' }))
    fireEvent.click(screen.getByRole('radio', { name: 'Fit entire cover' }))
    expect(cover).toHaveClass('visualization-media--fit')
    expect(first.container.querySelector('.visualization-time')).toBeInTheDocument()
    expect(JSON.parse(localStorage.getItem('music-device-preferences-v1')!).coverLayout).toBe('fit')

    fireEvent.click(screen.getByRole('button', { name: /^Steven and Alex in the Night Woods/ }))
    expect(first.container.querySelector('video.visualization-media')).toBeInTheDocument()
    expect(first.container.querySelector('.visualization-time')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Visualization settings' }))
    fireEvent.click(screen.getByRole('button', { name: /^Album cover/ }))
    expect(screen.getByRole('img', { name: 'Album cover' })).toHaveClass('visualization-media--fit')
    expect(first.container.querySelector('.visualization-time')).toBeInTheDocument()

    first.unmount()
    const second = mount('cover-1')
    expect(screen.getByRole('img', { name: 'Album cover' })).toHaveClass('visualization-media--fit')
    expect(second.container.querySelector('.visualization-time')).toBeInTheDocument()
  })
})
