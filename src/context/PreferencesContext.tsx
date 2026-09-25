/* oxlint-disable react/only-export-components */
import { createContext, useContext, useState, type ReactNode } from 'react'

const STORAGE_KEY = 'music-device-preferences-v1'

export type VisualizationMode = 'cover' | 'night-woods'

interface DevicePreferences {
  reducedArtwork: boolean
  visualizationMode: VisualizationMode
}

interface PreferencesContextValue extends DevicePreferences {
  setReducedArtwork: (enabled: boolean) => void
  setVisualizationMode: (mode: VisualizationMode) => void
}

const defaultPreferences: DevicePreferences = { reducedArtwork: false, visualizationMode: 'cover' }
const PreferencesContext = createContext<PreferencesContextValue | null>(null)

function loadPreferences(): DevicePreferences {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '') as Partial<DevicePreferences>
    return {
      reducedArtwork: saved.reducedArtwork === true,
      visualizationMode: saved.visualizationMode === 'night-woods' ? 'night-woods' : 'cover',
    }
  } catch {
    return defaultPreferences
  }
}

export function PreferencesProvider({ children }: { children: ReactNode }) {
  const [preferences, setPreferences] = useState(loadPreferences)

  const setReducedArtwork = (enabled: boolean) => {
    setPreferences((current) => {
      const next = { ...current, reducedArtwork: enabled }
      localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
      return next
    })
  }

  const setVisualizationMode = (mode: VisualizationMode) => {
    setPreferences((current) => {
      const next = { ...current, visualizationMode: mode }
      localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
      return next
    })
  }

  return (
    <PreferencesContext.Provider value={{ ...preferences, setReducedArtwork, setVisualizationMode }}>
      {children}
    </PreferencesContext.Provider>
  )
}

export function usePreferences() {
  const context = useContext(PreferencesContext)
  if (!context) throw new Error('usePreferences must be used inside PreferencesProvider')
  return context
}
