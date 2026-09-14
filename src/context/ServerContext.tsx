/* oxlint-disable react/only-export-components */
import { createContext, useContext, useState, type ReactNode } from 'react'
import type { ServerProfile } from '../types'

const STORAGE_KEY = 'music-servers-v1'
const LEGACY_STORAGE_KEY = 'hearth-music-servers-v1'

interface StoredServers {
  profiles: ServerProfile[]
  activeId: string | null
}

interface ServerContextValue extends StoredServers {
  activeServer: ServerProfile | null
  saveProfile: (profile: ServerProfile) => void
  removeProfile: (id: string) => void
  selectProfile: (id: string) => void
}

const ServerContext = createContext<ServerContextValue | null>(null)

function loadServers(): StoredServers {
  try {
    const serialized = localStorage.getItem(STORAGE_KEY) ?? localStorage.getItem(LEGACY_STORAGE_KEY) ?? ''
    const saved = JSON.parse(serialized) as StoredServers
    if (Array.isArray(saved.profiles)) {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(saved))
      return saved
    }
  } catch {
    // A malformed local profile should not prevent setup from loading.
  }
  return { profiles: [], activeId: null }
}

export function ServerProvider({ children }: { children: ReactNode }) {
  const [stored, setStored] = useState(loadServers)

  const update = (next: StoredServers) => {
    setStored(next)
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
  }

  const saveProfile = (profile: ServerProfile) => {
    const exists = stored.profiles.some((item) => item.id === profile.id)
    update({
      profiles: exists
        ? stored.profiles.map((item) => (item.id === profile.id ? profile : item))
        : [...stored.profiles, profile],
      activeId: stored.activeId ?? profile.id,
    })
  }

  const removeProfile = (id: string) => {
    const profiles = stored.profiles.filter((profile) => profile.id !== id)
    update({ profiles, activeId: stored.activeId === id ? (profiles[0]?.id ?? null) : stored.activeId })
  }

  const selectProfile = (id: string) => update({ ...stored, activeId: id })
  const activeServer = stored.profiles.find((profile) => profile.id === stored.activeId) ?? null

  return (
    <ServerContext.Provider
      value={{ ...stored, activeServer, saveProfile, removeProfile, selectProfile }}
    >
      {children}
    </ServerContext.Provider>
  )
}

export function useServers() {
  const context = useContext(ServerContext)
  if (!context) throw new Error('useServers must be used inside ServerProvider')
  return context
}
