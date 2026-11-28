import { useEffect, useRef, useState } from 'react'
import { Play } from 'lucide-react'
import { useQueuePlayer } from '../context/PlayerContext'
import type { Song } from '../types'

export function PlayGenreButton({ load, identity }: {
  load: (signal: AbortSignal) => Promise<Song[]>
  identity: string
}) {
  return <GenrePlaybackButton key={identity} load={load} />
}

function GenrePlaybackButton({ load }: { load: (signal: AbortSignal) => Promise<Song[]> }) {
  const { playGenre } = useQueuePlayer()
  const request = useRef<AbortController | null>(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => () => { request.current?.abort(); request.current = null }, [])
  const play = async () => {
    if (request.current) return
    const controller = new AbortController()
    request.current = controller
    setLoading(true)
    setError(null)
    try {
      const songs = await load(controller.signal)
      if (controller.signal.aborted) return
      if (!songs.length) setError('There are no playable songs in this genre.')
      else playGenre(songs)
    } catch (reason) {
      if (!controller.signal.aborted) setError(reason instanceof Error ? reason.message : 'Could not load this genre. Try again.')
    } finally {
      if (request.current === controller) { request.current = null; setLoading(false) }
    }
  }
  return <div><button className="button play-album" type="button" disabled={loading} onClick={() => void play()}><Play fill="currentColor" />{loading ? 'Loading genre…' : 'Play genre'}</button>{error && <p role="alert">{error}</p>}</div>
}
