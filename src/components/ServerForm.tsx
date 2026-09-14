import { useState, type FormEvent } from 'react'
import { Check, LoaderCircle } from 'lucide-react'
import { normalizeServerUrl, subsonic } from '../lib/subsonic'
import { createId } from '../lib/random'
import type { ServerProfile } from '../types'

export function ServerForm({
  initial,
  onSave,
  submitLabel = 'Save server',
}: {
  initial?: ServerProfile
  onSave: (profile: ServerProfile) => void
  submitLabel?: string
}) {
  const [name, setName] = useState(initial?.name ?? '')
  const [url, setUrl] = useState(initial?.url ?? 'http://')
  const [username, setUsername] = useState(initial?.username ?? '')
  const [password, setPassword] = useState(initial?.password ?? '')
  const [maxBitRate, setMaxBitRate] = useState(String(initial?.maxBitRate ?? ''))
  const [profileId] = useState(() => initial?.id ?? createId())
  const [status, setStatus] = useState<'idle' | 'testing' | 'success'>('idle')
  const [error, setError] = useState('')

  const profile = (): ServerProfile => ({
    id: profileId,
    name: name.trim(),
    url: normalizeServerUrl(url),
    username: username.trim(),
    password,
    maxBitRate: maxBitRate ? Number(maxBitRate) : undefined,
  })

  const test = async () => {
    setStatus('testing')
    setError('')
    try {
      await subsonic.ping(profile())
      setStatus('success')
    } catch (reason) {
      setStatus('idle')
      setError(reason instanceof Error ? reason.message : 'Connection failed.')
    }
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    onSave(profile())
  }

  return (
    <form className="server-form" onSubmit={submit}>
      <label>
        <span>Server name</span>
        <input required value={name} onChange={(event) => setName(event.target.value)} placeholder="Living room" />
      </label>
      <label className="field-wide">
        <span>Server address</span>
        <input required type="url" value={url} onChange={(event) => setUrl(event.target.value)} placeholder="http://192.168.1.10:4533" />
        <small>Use the base Navidrome address, without /rest.</small>
      </label>
      <label>
        <span>Username</span>
        <input required autoComplete="username" value={username} onChange={(event) => setUsername(event.target.value)} />
      </label>
      <label>
        <span>Password</span>
        <input required type="password" autoComplete="current-password" value={password} onChange={(event) => setPassword(event.target.value)} />
      </label>
      <label>
        <span>Maximum bitrate</span>
        <select value={maxBitRate} onChange={(event) => setMaxBitRate(event.target.value)}>
          <option value="">Original quality</option>
          <option value="320">320 kbps</option>
          <option value="192">192 kbps</option>
          <option value="128">128 kbps</option>
        </select>
      </label>
      {error && <p className="form-error field-wide">{error}</p>}
      <div className="form-actions field-wide">
        <button className="button button--secondary" type="button" onClick={() => void test()} disabled={status === 'testing'}>
          {status === 'testing' && <LoaderCircle className="spin" />}
          {status === 'success' && <Check />}
          {status === 'success' ? 'Connected' : 'Test connection'}
        </button>
        <button className="button" type="submit">{submitLabel}</button>
      </div>
    </form>
  )
}
