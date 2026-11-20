/* oxlint-disable react/only-export-components */
import { createContext, useContext, useState, type ReactNode } from 'react'

const STORAGE_KEY = 'music-device-preferences-v1'

export type VisualizationMode = 'cover' | 'night-woods'
export type CoverLayout = 'fill' | 'fit'

interface DevicePreferences {
  reducedArtwork: boolean
  visualizationMode: VisualizationMode
  visualizationShowTime: boolean
  coverLayout: CoverLayout
}

interface PreferencesContextValue extends DevicePreferences {
  setReducedArtwork: (enabled: boolean) => void
  setVisualizationMode: (mode: VisualizationMode) => void
  setVisualizationShowTime: (enabled: boolean) => void
  setCoverLayout: (layout: CoverLayout) => void
}

const defaultPreferences: DevicePreferences = { reducedArtwork: false, visualizationMode: 'cover', visualizationShowTime: true, coverLayout: 'fill' }
const PreferencesContext = createContext<PreferencesContextValue | null>(null)

function loadPreferences(): DevicePreferences {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '') as Partial<DevicePreferences>
    return {
      reducedArtwork: saved.reducedArtwork === true,
      visualizationMode: saved.visualizationMode === 'night-woods' ? 'night-woods' : 'cover',
      visualizationShowTime: saved.visualizationShowTime !== false,
      coverLayout: saved.coverLayout === 'fit' ? 'fit' : 'fill',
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

  const setVisualizationShowTime = (enabled: boolean) => {
    setPreferences((current) => {
      const next = { ...current, visualizationShowTime: enabled }
      localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
      return next
    })
  }

  const setCoverLayout = (layout: CoverLayout) => {
    setPreferences((current) => {
      const next = { ...current, coverLayout: layout }
      localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
      return next
    })
  }

  return (
    <PreferencesContext.Provider value={{ ...preferences, setReducedArtwork, setVisualizationMode, setVisualizationShowTime, setCoverLayout }}>
      {children}
    </PreferencesContext.Provider>
  )
}

export function usePreferences() {
  const context = useContext(PreferencesContext)
  if (!context) throw new Error('usePreferences must be used inside PreferencesProvider')
  return context
}
