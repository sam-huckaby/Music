import { Disc3 } from 'lucide-react'
import { useMemo, useState } from 'react'
import { artworkUrl } from '../lib/subsonic'
import { useServers } from '../context/ServerContext'

interface ArtworkProps {
  coverArt?: string
  alt: string
  size?: number
  round?: boolean
}

export function Artwork({ coverArt, alt, size = 320, round = false }: ArtworkProps) {
  const { activeServer } = useServers()
  const [failedSrc, setFailedSrc] = useState('')
  const src = useMemo(
    () => (activeServer ? artworkUrl(activeServer, coverArt, size) : ''),
    [activeServer, coverArt, size],
  )

  if (!src || failedSrc === src) {
    return (
      <div className={`artwork artwork--fallback ${round ? 'artwork--round' : ''}`} aria-label={alt}>
        <Disc3 aria-hidden="true" />
      </div>
    )
  }

  return (
    <img
      className={`artwork ${round ? 'artwork--round' : ''}`}
      src={src}
      alt={alt}
      loading="lazy"
      onError={() => setFailedSrc(src)}
    />
  )
}
