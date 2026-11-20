import { fireEvent, render, screen } from '@testing-library/react'
import { beforeEach, describe, expect, it } from 'vitest'
import { PreferencesProvider, usePreferences } from './PreferencesContext'

function PreferenceSwitch() {
  const { reducedArtwork, setReducedArtwork } = usePreferences()
  return (
    <input
      type="checkbox"
      aria-label="Reduced artwork"
      checked={reducedArtwork}
      onChange={(event) => setReducedArtwork(event.target.checked)}
    />
  )
}

describe('PreferencesProvider', () => {
  beforeEach(() => localStorage.clear())

  it('defaults to full-quality artwork and persists a device-only choice', () => {
    const first = render(<PreferencesProvider><PreferenceSwitch /></PreferencesProvider>)
    const checkbox = screen.getByRole('checkbox', { name: 'Reduced artwork' })

    expect(checkbox).not.toBeChecked()
    fireEvent.click(checkbox)
    expect(checkbox).toBeChecked()
    expect(localStorage.getItem('music-device-preferences-v1')).toBe('{"reducedArtwork":true,"visualizationMode":"cover","visualizationShowTime":true,"coverLayout":"fill"}')

    first.unmount()
    render(<PreferencesProvider><PreferenceSwitch /></PreferencesProvider>)
    expect(screen.getByRole('checkbox', { name: 'Reduced artwork' })).toBeChecked()
  })
})
