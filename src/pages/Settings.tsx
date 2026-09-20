import { useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { Check, Plus, Server, Trash2, X } from 'lucide-react'
import { ServerForm } from '../components/ServerForm'
import { usePreferences } from '../context/PreferencesContext'
import { useServers } from '../context/ServerContext'
import type { ServerProfile } from '../types'

export function SettingsPage() {
  const { profiles, activeId, saveProfile, removeProfile, selectProfile } = useServers()
  const queryClient = useQueryClient()
  const { reducedArtwork, setReducedArtwork } = usePreferences()
  const [editing, setEditing] = useState<ServerProfile | 'new' | null>(null)

  const clearServerData = () => {
    void queryClient.cancelQueries()
    queryClient.clear()
  }

  const activateServer = (id: string) => {
    clearServerData()
    selectProfile(id)
  }

  const removeServer = (id: string) => {
    if (id === activeId) clearServerData()
    removeProfile(id)
  }

  const saveServer = (profile: ServerProfile) => {
    if (profile.id === activeId) clearServerData()
    saveProfile(profile)
    setEditing(null)
  }

  return (
    <div className="page settings-page">
      <div className="library-heading"><div><p className="eyebrow">Music</p><h1>Settings</h1><span>Preferences saved by this browser.</span></div></div>
      <section className="settings-section">
        <div><p className="eyebrow">This device</p><h2>Artwork</h2></div>
        <label className="setting-row">
          <span><strong>Reduced artwork quality</strong><small>Request smaller images to use less memory. This applies only to this device.</small></span>
          <input type="checkbox" role="switch" checked={reducedArtwork} onChange={(event) => setReducedArtwork(event.target.checked)} />
        </label>
      </section>
      <section className="settings-section">
        <div className="settings-section-heading"><div><p className="eyebrow">Connections</p><h2>Music servers</h2><span>Choose which collection Music is using.</span></div><button className="button" type="button" onClick={() => setEditing('new')}><Plus /> Add server</button></div>
      <div className="server-list">
        {profiles.map((profile) => (
          <article className={profile.id === activeId ? 'server-card server-card--active' : 'server-card'} key={profile.id}>
            <Server /><div><strong>{profile.name}</strong><span>{profile.url}</span><small>{profile.username}{profile.maxBitRate ? ` · ${profile.maxBitRate} kbps` : ' · original quality'}</small></div>
            {profile.id === activeId ? <span className="active-label"><Check /> Active</span> : <button className="button button--secondary" type="button" onClick={() => activateServer(profile.id)}>Use server</button>}
            <button className="text-button" type="button" onClick={() => setEditing(profile)}>Edit</button>
            <button className="icon-button danger" type="button" aria-label={`Remove ${profile.name}`} disabled={profiles.length === 1} onClick={() => removeServer(profile.id)}><Trash2 /></button>
          </article>
        ))}
      </div>
      </section>
      {editing && <div className="modal-backdrop"><section className="modal" role="dialog" aria-modal="true" aria-label={editing === 'new' ? 'Add server' : 'Edit server'}><button className="modal-close icon-button" type="button" onClick={() => setEditing(null)} aria-label="Close"><X /></button><p className="eyebrow">Server profile</p><h2>{editing === 'new' ? 'Add another library' : `Edit ${editing.name}`}</h2><ServerForm initial={editing === 'new' ? undefined : editing} onSave={saveServer} /></section></div>}
    </div>
  )
}
