import { useContext } from 'react'
import { Link } from 'react-router-dom'
import { ArtistHrefContext } from '../context/ArtistHrefContext'

export function ArtistLink({ name, id, className }: { name?: string; id?: string; className?: string }) {
  const href = useContext(ArtistHrefContext)
  if (!name) return <span>Unknown artist</span>
  return <Link className={className ?? 'artist-name-link'} to={href(name, id)}>{name}</Link>
}
