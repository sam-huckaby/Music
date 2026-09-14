import { useState } from 'react'
import { Check, Plus, Server, Trash2, X } from 'lucide-react'
import { ServerForm } from '../components/ServerForm'
import { useServers } from '../context/ServerContext'
import type { ServerProfile } from '../types'

export function ServersPage() {
  const { profiles, activeId, saveProfile, removeProfile, selectProfile } = useServers()
  const [editing, setEditing] = useState<ServerProfile | 'new' | null>(null)

  return (
    <div className="page servers-page">
      <div className="library-heading"><div><p className="eyebrow">Settings</p><h1>Music servers</h1><span>Choose which collection Music is using.</span></div><button className="button" type="button" onClick={() => setEditing('new')}><Plus /> Add server</button></div>
      <div className="server-list">
        {profiles.map((profile) => (
          <article className={profile.id === activeId ? 'server-card server-card--active' : 'server-card'} key={profile.id}>
            <Server /><div><strong>{profile.name}</strong><span>{profile.url}</span><small>{profile.username}{profile.maxBitRate ? ` · ${profile.maxBitRate} kbps` : ' · original quality'}</small></div>
            {profile.id === activeId ? <span className="active-label"><Check /> Active</span> : <button className="button button--secondary" type="button" onClick={() => selectProfile(profile.id)}>Use server</button>}
            <button className="text-button" type="button" onClick={() => setEditing(profile)}>Edit</button>
            <button className="icon-button danger" type="button" aria-label={`Remove ${profile.name}`} disabled={profiles.length === 1} onClick={() => removeProfile(profile.id)}><Trash2 /></button>
          </article>
        ))}
      </div>
      {editing && <div className="modal-backdrop"><section className="modal" role="dialog" aria-modal="true" aria-label={editing === 'new' ? 'Add server' : 'Edit server'}><button className="modal-close icon-button" type="button" onClick={() => setEditing(null)} aria-label="Close"><X /></button><p className="eyebrow">Server profile</p><h2>{editing === 'new' ? 'Add another library' : `Edit ${editing.name}`}</h2><ServerForm initial={editing === 'new' ? undefined : editing} onSave={(profile) => { saveProfile(profile); setEditing(null) }} /></section></div>}
    </div>
  )
}
