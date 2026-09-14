import { Navigate, useNavigate } from 'react-router-dom'
import { ServerForm } from '../components/ServerForm'
import { useServers } from '../context/ServerContext'

export function SetupPage() {
  const { profiles, saveProfile } = useServers()
  const navigate = useNavigate()
  if (profiles.length) return <Navigate to="/" replace />

  return (
    <main className="setup-page">
      <section className="setup-story">
        <span className="brand-mark brand-mark--large">M</span>
        <p className="eyebrow">Your music, where you live</p>
        <h1>Bring the library home.</h1>
        <p>Connect Music to Navidrome and turn this screen into a window onto your collection.</p>
        <div className="record-lines" aria-hidden="true"><i /><i /><i /><i /></div>
      </section>
      <section className="setup-panel">
        <div><p className="step-label">Step 1 of 1</p><h2>Connect a server</h2><p>You can add and switch between more servers later.</p></div>
        <ServerForm onSave={(profile) => { saveProfile(profile); navigate('/') }} submitLabel="Enter your library" />
        <p className="security-note">Credentials are stored only in this browser. Use this prototype on a trusted network.</p>
      </section>
    </main>
  )
}
