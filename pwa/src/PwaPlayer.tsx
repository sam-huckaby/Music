import { useEffect, useState, type ReactNode } from 'react'
import { PlayerProvider } from '../../src/context/PlayerContext'
import { AudioBuffer } from './audio-buffer'
import { stopActiveBook } from './books'

export function PwaPlayer({ children }: { children: ReactNode }) {
  const [buffer] = useState(() => new AudioBuffer())
  useEffect(() => {
    window.addEventListener('online', buffer.retry)
    return () => window.removeEventListener('online', buffer.retry)
  }, [buffer])
  return <PlayerProvider sourceUrl={buffer.sourceUrl} audioBuffer={buffer} mediaSessionControls onMusicStart={stopActiveBook}>
    {children}
  </PlayerProvider>
}
