import { useDeferredValue, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Check, ChevronLeft, Pencil, Play, Search, Trash2, X } from 'lucide-react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { NewPlaylistCard, PlaylistCard, PlaylistCircle } from '../components/PlaylistCard'
import { formatTime, SongList } from '../components/Media'
import { ArtistLink } from '../components/ArtistLink'
import { useQueuePlayer } from '../context/PlayerContext'
import { useServers } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import type { Playlist, Song } from '../types'
import { ErrorPanel } from './Home'

export function PlaylistsPage() {
  const server = useServers().activeServer!
  const playlists = useQuery({ queryKey: ['playlists', server.id], queryFn: ({ signal }) => subsonic.getPlaylists(server, signal) })
  return <div className="page">
    <header className="library-heading"><div><p className="eyebrow">Your collection</p><h1>Playlists</h1><span>Make a mix and keep it on the shelf.</span></div></header>
    {playlists.error && <ErrorPanel error={playlists.error} retry={() => void playlists.refetch()} />}
    {playlists.isLoading && <div className="loading-copy">Finding your playlists...</div>}
    <div className="media-grid genre-grid"><NewPlaylistCard />{playlists.data?.map((playlist) => <PlaylistCard key={playlist.id} playlist={playlist} />)}</div>
  </div>
}

export function PlaylistDetailPage() {
  const { playlistId = '' } = useParams()
  const server = useServers().activeServer!
  const navigate = useNavigate()
  const { playQueue } = useQueuePlayer()
  const playlist = useQuery({ queryKey: ['playlist', server.id, playlistId], queryFn: ({ signal }) => subsonic.getPlaylist(server, playlistId, signal) })
  if (playlist.error) return <div className="page"><ErrorPanel error={playlist.error} retry={() => void playlist.refetch()} /></div>
  if (!playlist.data) return <div className="page loading-copy">Opening your playlist...</div>
  const songs = playlist.data.entry ?? []
  return <div className="page detail-page">
    <header className="album-hero">
      <div className="album-art-column"><button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button><PlaylistCircle name={playlist.data.name} /></div>
      <div><p className="eyebrow">Playlist</p><h1>{playlist.data.name}</h1>
        <p className="album-meta">{songs.length} {songs.length === 1 ? 'song' : 'songs'} · {formatTime(playlist.data.duration ?? songs.reduce((total, song) => total + (song.duration ?? 0), 0))}</p>
        <div className="playlist-actions"><button className="button play-album" type="button" disabled={!songs.length} onClick={() => playQueue(songs)}><Play fill="currentColor" /> Play playlist</button>
          {playlist.data.readonly === false && <Link className="button button--secondary" to={`/playlists/${playlistId}/edit`} replace><Pencil /> Edit</Link>}</div>
      </div>
    </header>
    <SongList songs={songs} label={`${playlist.data.name} track list`} />
  </div>
}

export function PlaylistEditorPage() {
  const { playlistId } = useParams()
  const server = useServers().activeServer!
  const client = useQueryClient()
  const navigate = useNavigate()
  const [name, setName] = useState('')
  const [search, setSearch] = useState('')
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [deleteError, setDeleteError] = useState('')
  const idRef = useRef(playlistId)
  const savedName = useRef('')
  const pending = useRef<Promise<void>>(Promise.resolve())
  const pendingCount = useRef(0)
  const deleteButtonRef = useRef<HTMLButtonElement>(null)
  const nameRef = useRef(name)
  nameRef.current = name
  useLayoutEffect(() => { window.scrollTo(0, 0) }, [])
  const detail = useQuery({
    queryKey: ['playlist', server.id, playlistId],
    queryFn: ({ signal }) => subsonic.getPlaylist(server, playlistId!, signal),
    enabled: !!playlistId,
  })
  const deferredSearch = useDeferredValue(search.trim())
  const results = useQuery({
    queryKey: ['playlist-song-search', server.id, deferredSearch],
    queryFn: ({ signal }) => subsonic.searchSongs(server, deferredSearch, signal),
    enabled: deferredSearch.length >= 2,
  })

  useEffect(() => {
    if (detail.data && !savedName.current) {
      savedName.current = detail.data.name
      setName(detail.data.name)
    }
  }, [detail.data])

  // Keep writes in order: a quick sequence of taps must never reorder or drop occurrences.
  const enqueue = (action: () => Promise<void>) => {
    pendingCount.current++
    setBusy(true)
    pending.current = pending.current.catch(() => undefined).then(action).catch((reason: unknown) => { setError(reason) }).finally(() => {
      pendingCount.current--
      if (!pendingCount.current) setBusy(false)
    })
    return pending.current
  }
  const refresh = async (id: string) => {
    await Promise.all([
      client.invalidateQueries({ queryKey: ['playlist', server.id, id] }),
      client.invalidateQueries({ queryKey: ['playlists', server.id] }),
    ])
  }
  const persistName = (value: string) => enqueue(async () => {
    const trimmed = value.trim()
    if (!trimmed || trimmed === savedName.current) return
    if (!idRef.current) {
      const created = await subsonic.createPlaylist(server, trimmed)
      idRef.current = created.id
      savedName.current = trimmed
      client.setQueryData(['playlist', server.id, created.id], { ...created, entry: created.entry ?? [] })
      navigate(`/playlists/${created.id}/edit`, { replace: true })
    } else {
      await subsonic.updatePlaylist(server, idRef.current, { name: trimmed })
      savedName.current = trimmed
    }
    await refresh(idRef.current)
  })

  useEffect(() => {
    if (confirmDelete) return
    if (!name.trim() || name.trim() === savedName.current) return
    const timeout = window.setTimeout(() => { void persistName(name) }, 500)
    return () => window.clearTimeout(timeout)
  // The save timer tracks the typed name; pending writes are serialized by enqueue.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [name, server.id, confirmDelete])

  const deletePlaylist = async () => {
    const id = idRef.current
    if (!id || deleting) return
    setDeleting(true)
    setDeleteError('')
    try {
      await pending.current
      await subsonic.deletePlaylist(server, id)
      client.setQueryData<Playlist[]>(['playlists', server.id], (playlists) => playlists?.filter((playlist) => playlist.id !== id))
      client.removeQueries({ queryKey: ['playlist', server.id, id] })
      navigate('/playlists', { replace: true })
      void client.invalidateQueries({ queryKey: ['playlists', server.id] })
    } catch (reason) {
      setDeleteError(reason instanceof Error ? reason.message : 'Could not delete this playlist.')
      setDeleting(false)
    }
  }

  const add = (song: Song) => {
    setError(null)
    void enqueue(async () => {
      if (!idRef.current) {
        const trimmed = nameRef.current.trim()
        if (!trimmed) throw new Error('Name your playlist before adding songs.')
        const created = await subsonic.createPlaylist(server, trimmed)
        idRef.current = created.id
        savedName.current = trimmed
        client.setQueryData(['playlist', server.id, created.id], { ...created, entry: created.entry ?? [] })
        navigate(`/playlists/${created.id}/edit`, { replace: true })
      }
      await subsonic.updatePlaylist(server, idRef.current, { songIdToAdd: [song.id] })
      await refresh(idRef.current)
    })
  }
  const remove = (index: number) => {
    if (!idRef.current) return
    setError(null)
    void enqueue(async () => {
      await subsonic.updatePlaylist(server, idRef.current!, { songIndexToRemove: [index] })
      await refresh(idRef.current!)
    })
  }

  if (detail.error) return <div className="page"><ErrorPanel error={detail.error} retry={() => void detail.refetch()} /></div>
  if (playlistId && !detail.data) return <div className="page loading-copy">Opening your playlist...</div>
  if (detail.data?.readonly !== false && playlistId) return <div className="page"><ErrorPanel error={new Error('This playlist cannot be edited.')} /><Link to={`/playlists/${playlistId}`}>Back to playlist</Link></div>
  const songs = detail.data?.entry ?? []
  const inPlaylist = new Set(songs.map((song) => song.id))
  return <div className="page playlist-editor">
    <div className="playlist-editor-toolbar">
      <button className="back-button" type="button" onClick={() => navigate(idRef.current ? `/playlists/${idRef.current}` : '/playlists', { replace: !!idRef.current })}><ChevronLeft /> {playlistId ? 'Done' : 'Back'}</button>
      {playlistId && <button ref={deleteButtonRef} className="playlist-delete-button" type="button" onClick={() => { setDeleteError(''); setConfirmDelete(true) }}>Delete</button>}
    </div>
    <header className="playlist-editor-hero">
      <PlaylistCircle name={name} />
      <div className="playlist-editor-info">
        <label className="sr-only" htmlFor="playlist-name">Playlist name</label>
        <input id="playlist-name" autoFocus={!playlistId} value={name} onChange={(event) => { setName(event.target.value); setError(null) }} onBlur={() => { if (!name.trim() && idRef.current) setError(new Error('Playlist name cannot be empty.')); else if (name.trim() && name.trim() !== savedName.current) void persistName(name) }} placeholder="Name your playlist" />
        <span className="playlist-save-status" role="status">{busy ? 'Saving…' : idRef.current ? 'Saved to your library' : 'Your playlist saves automatically'}</span>
        <span className="playlist-song-count">{songs.length} {songs.length === 1 ? 'song' : 'songs'}</span>
      </div>
    </header>
    <section className="playlist-editor-songs">
      <div className="search-box playlist-search"><Search aria-hidden="true" /><input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search songs" aria-label="Search songs to add" />{search && <button type="button" aria-label="Clear song search" onClick={() => setSearch('')}><X /></button>}</div>
      {error !== null && <ErrorPanel error={error} />}
      {search.trim() ? <>
        {search.trim().length < 2 && <p className="playlist-hint">Type at least two characters to search.</p>}
        {results.isLoading && <div className="loading-copy">Searching songs...</div>}
        {results.error && <ErrorPanel error={results.error} retry={() => void results.refetch()} />}
        {deferredSearch === search.trim() && results.data?.length === 0 && <p className="playlist-hint">No songs found.</p>}
        <ul className="playlist-pick-list" aria-label="Song search results">{deferredSearch === search.trim() && results.data?.map((song) => <li key={song.id}><button type="button" onClick={() => add(song)} aria-label={`Add ${song.title} to playlist`}><span className="song-copy"><strong>{song.title}</strong></span><span className="playlist-check">{inPlaylist.has(song.id) ? <Check aria-label="In playlist" /> : '+'}</span></button>{song.artist ? <ArtistLink name={song.artist} id={song.artistId} className="playlist-artist-link" /> : <span className="playlist-artist-link">{song.album ?? 'Unknown artist'}</span>}</li>)}</ul>
      </> : <>
        <h3>Current playlist</h3>
        {!songs.length && <p className="playlist-hint">Search for songs above to start your playlist.</p>}
        <ol className="playlist-current-list" aria-label="Current playlist">{songs.map((song, index) => <li key={`${index}-${song.id}`}><span className="playlist-position">{index + 1}</span><span className="song-copy"><strong>{song.title}</strong>{song.artist ? <ArtistLink name={song.artist} id={song.artistId} /> : <span>{song.album ?? 'Unknown artist'}</span>}</span><button type="button" aria-label={`Remove occurrence ${index + 1} of ${song.title}`} onClick={() => remove(index)} disabled={busy}><Trash2 /></button></li>)}</ol>
      </>}
    </section>
    {confirmDelete && <DeletePlaylistDialog name={name} deleting={deleting} error={deleteError} onCancel={() => { setConfirmDelete(false); deleteButtonRef.current?.focus() }} onConfirm={() => void deletePlaylist()} />}
  </div>
}

function DeletePlaylistDialog({ name, deleting, error, onCancel, onConfirm }: {
  name: string
  deleting: boolean
  error: string
  onCancel: () => void
  onConfirm: () => void
}) {
  const cancelRef = useRef<HTMLButtonElement>(null)
  useEffect(() => { cancelRef.current?.focus() }, [])
  return <div className="playlist-dialog-backdrop" onPointerDown={(event) => { if (event.target === event.currentTarget && !deleting) onCancel() }}>
    <section className="playlist-dialog playlist-delete-dialog" role="dialog" aria-modal="true" aria-labelledby="delete-playlist-heading" aria-describedby="delete-playlist-description" onKeyDown={(event) => {
      if (event.key === 'Escape' && !deleting) onCancel()
      if (event.key === 'Tab') {
        const buttons = [...event.currentTarget.querySelectorAll<HTMLButtonElement>('button:not(:disabled)')]
        if (event.shiftKey && document.activeElement === buttons[0]) { event.preventDefault(); buttons.at(-1)?.focus() }
        else if (!event.shiftKey && document.activeElement === buttons.at(-1)) { event.preventDefault(); buttons[0]?.focus() }
      }
    }}>
      <h2 id="delete-playlist-heading">Delete playlist?</h2>
      <p id="delete-playlist-description">Delete “{name}” from your library? This cannot be undone.</p>
      {error && <p className="playlist-dialog-error" role="alert">{error}</p>}
      <div className="playlist-delete-actions">
        <button ref={cancelRef} className="button button--secondary" type="button" disabled={deleting} onClick={onCancel}>Cancel</button>
        <button className="button playlist-delete-confirm" type="button" disabled={deleting} onClick={onConfirm}>{deleting ? 'Deleting…' : 'Delete playlist'}</button>
      </div>
    </section>
  </div>
}
