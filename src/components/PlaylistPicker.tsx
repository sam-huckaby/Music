import { useEffect, useEffectEvent, useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ListPlus, Search, X } from 'lucide-react'
import { createPortal } from 'react-dom'
import { useServers } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import type { Song } from '../types'

export function PlaylistPicker({ song, onClose }: { song: Song; onClose: () => void }) {
  const server = useServers().activeServer!
  const client = useQueryClient()
  const [filter, setFilter] = useState('')
  const [error, setError] = useState('')
  const [status, setStatus] = useState('')
  const [saving, setSaving] = useState(false)
  const input = useRef<HTMLInputElement>(null)
  const previousFocus = useRef(document.activeElement as HTMLElement | null)
  const closeFromKeyboard = useEffectEvent(onClose)
  const playlists = useQuery({ queryKey: ['playlists', server.id], queryFn: ({ signal }) => subsonic.getPlaylists(server, signal) })

  useEffect(() => {
    input.current?.focus()
    const focus = previousFocus.current
    const escape = (event: KeyboardEvent) => {
      if (event.key === 'Escape') closeFromKeyboard()
      if (event.key !== 'Tab') return
      const controls = [...document.querySelectorAll<HTMLElement>('.playlist-dialog button:not(:disabled), .playlist-dialog input:not(:disabled)')]
      if (event.shiftKey && document.activeElement === controls[0]) { event.preventDefault(); controls.at(-1)?.focus() }
      else if (!event.shiftKey && document.activeElement === controls.at(-1)) { event.preventDefault(); controls[0]?.focus() }
    }
    document.addEventListener('keydown', escape)
    return () => { document.removeEventListener('keydown', escape); focus?.focus() }
  }, [])

  const add = async (id: string, name: string) => {
    setSaving(true)
    setError('')
    try {
      await subsonic.updatePlaylist(server, id, { songIdToAdd: [song.id] })
      await Promise.all([
        client.invalidateQueries({ queryKey: ['playlists', server.id] }),
        client.invalidateQueries({ queryKey: ['playlist', server.id, id] }),
      ])
      setStatus(`Added to ${name}`)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not add this song.')
    } finally {
      setSaving(false)
    }
  }
  const matches = (playlists.data ?? []).filter((playlist) => playlist.readonly === false && playlist.name.toLocaleLowerCase().includes(filter.trim().toLocaleLowerCase()))
  return createPortal(<div className="playlist-dialog-backdrop" onPointerDown={(event) => { if (event.target === event.currentTarget) onClose() }}>
    <section className="playlist-dialog" role="dialog" aria-modal="true" aria-label={`Add ${song.title} to playlist`}>
      <div className="playlist-dialog-heading"><div><p className="eyebrow">Save a song</p><h2>Add to playlist</h2><p>{song.title}</p></div><button type="button" className="icon-button" onClick={onClose} aria-label="Close playlist picker"><X /></button></div>
      <label className="filter-box"><Search aria-hidden="true" /><input ref={input} value={filter} onChange={(event) => setFilter(event.target.value)} placeholder="Find a playlist" aria-label="Find a playlist" /></label>
      {playlists.isLoading && <p className="playlist-hint">Loading playlists...</p>}
      {(playlists.error || error) && <p className="playlist-dialog-error" role="alert">{error || (playlists.error instanceof Error ? playlists.error.message : 'Could not load playlists.')}</p>}
      {status && <p className="playlist-dialog-success" role="status">{status}</p>}
      {!playlists.isLoading && !playlists.error && !matches.length && <p className="playlist-hint">{filter ? 'No matching editable playlists.' : 'No editable playlists yet.'}</p>}
      <ul className="playlist-dialog-list">{matches.map((playlist) => <li key={playlist.id}><button type="button" disabled={saving} onClick={() => void add(playlist.id, playlist.name)}><ListPlus /><span>{playlist.name}</span><small>{playlist.songCount} songs</small></button></li>)}</ul>
    </section>
  </div>, document.body)
}
