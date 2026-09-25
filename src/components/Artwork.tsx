import { Disc3 } from 'lucide-react'
import { useMemo, useState } from 'react'
import { artworkUrl } from '../lib/subsonic'
import { artworkRequestSize } from '../lib/artwork'
import { usePreferences } from '../context/PreferencesContext'
import { useServers } from '../context/ServerContext'

interface ArtworkProps {
  coverArt?: string
  alt: string
  size?: number
  round?: boolean
  className?: string
}

export function Artwork({ coverArt, alt, size = 320, round = false, className = '' }: ArtworkProps) {
  const { activeServer } = useServers()
  const { reducedArtwork } = usePreferences()
  const [failedSrc, setFailedSrc] = useState('')
  const requestSize = artworkRequestSize(size, reducedArtwork)
  const src = useMemo(
    () => (activeServer ? artworkUrl(activeServer, coverArt, requestSize) : ''),
    [activeServer, coverArt, requestSize],
  )

  if (!src || failedSrc === src) {
    return (
      <div className={`artwork artwork--fallback ${round ? 'artwork--round' : ''} ${className}`.trim()} aria-label={alt}>
        <Disc3 aria-hidden="true" />
      </div>
    )
  }

  return (
    <img
      className={`artwork ${round ? 'artwork--round' : ''} ${className}`.trim()}
      src={src}
      alt={alt}
      loading="lazy"
      decoding="async"
      onError={() => setFailedSrc(src)}
    />
  )
}
