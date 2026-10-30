import { Link } from 'react-router-dom'
import type { Album, Artist, Genre } from '../types'
import { genreColor, genreInitials } from '../lib/genres'
import { Artwork } from './Artwork'

export function AudiobookCard({ book }: { book: Album }) {
  return (
    <Link className="media-card audiobook-card" to={`/audiobooks/${book.id}`}>
      <Artwork coverArt={book.coverArt ?? book.id} alt={`${book.name} cover`} />
      <strong>{book.name}</strong>
      <span>{book.artist ?? 'Unknown author'}</span>
    </Link>
  )
}

export function AudiobookAuthorCard({ author }: { author: Artist }) {
  return (
    <Link className="media-card media-card--artist" to={`/audiobooks/authors/${author.id}`}>
      <Artwork coverArt={author.coverArt ?? author.id} alt={author.name} round />
      <strong>{author.name}</strong>
      <span>{author.albumCount ? `${author.albumCount} books` : 'Author'}</span>
    </Link>
  )
}

export function AudiobookGenreCard({ genre }: { genre: Genre }) {
  const label = genre.name ?? genre.value
  return (
    <Link className="media-card genre-card" to={`/audiobooks/genres/${encodeURIComponent(genre.value)}`}>
      <span className="genre-circle" style={{ backgroundColor: genreColor(label) }} aria-hidden="true">
        {genreInitials(label)}
      </span>
      <strong>{label}</strong>
      <span>{genre.albumCount} {genre.albumCount === 1 ? 'book' : 'books'}</span>
    </Link>
  )
}
