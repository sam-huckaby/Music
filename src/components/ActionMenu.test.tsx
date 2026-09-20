import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { ActionMenu } from './ActionMenu'

describe('ActionMenu', () => {
  it('opens, runs an action, and closes', () => {
    const play = vi.fn()
    render(<ActionMenu label="Track options" items={[{ label: 'Play', onSelect: play }]} />)

    fireEvent.click(screen.getByRole('button', { name: 'Track options' }))
    fireEvent.click(screen.getByRole('menuitem', { name: 'Play' }))

    expect(play).toHaveBeenCalledOnce()
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
  })

  it('closes on Escape and preserves disabled actions', () => {
    render(<ActionMenu label="Queue options" items={[{ label: 'Move up', disabled: true, onSelect: vi.fn() }]} />)

    const trigger = screen.getByRole('button', { name: 'Queue options' })
    fireEvent.click(trigger)
    expect(screen.getByRole('menuitem', { name: 'Move up' })).toBeDisabled()
    fireEvent.keyDown(document, { key: 'Escape' })

    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
    expect(trigger).toHaveFocus()
  })
})
