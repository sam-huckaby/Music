/* oxlint-disable react/only-export-components */
import { createContext, useContext, useState, type ReactNode } from 'react'

const STORAGE_KEY = 'music-device-preferences-v1'

interface DevicePreferences {
  reducedArtwork: boolean
}

interface PreferencesContextValue extends DevicePreferences {
  setReducedArtwork: (enabled: boolean) => void
}

const defaultPreferences: DevicePreferences = { reducedArtwork: false }
const PreferencesContext = createContext<PreferencesContextValue | null>(null)

function loadPreferences(): DevicePreferences {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '') as Partial<DevicePreferences>
    return { reducedArtwork: saved.reducedArtwork === true }
  } catch {
    return defaultPreferences
  }
}

export function PreferencesProvider({ children }: { children: ReactNode }) {
  const [preferences, setPreferences] = useState(loadPreferences)

  const setReducedArtwork = (enabled: boolean) => {
    const next = { ...preferences, reducedArtwork: enabled }
    setPreferences(next)
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
  }

  return (
    <PreferencesContext.Provider value={{ ...preferences, setReducedArtwork }}>
      {children}
    </PreferencesContext.Provider>
  )
}

export function usePreferences() {
  const context = useContext(PreferencesContext)
  if (!context) throw new Error('usePreferences must be used inside PreferencesProvider')
  return context
}
