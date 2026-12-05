import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { ArrowRight, ChevronLeft, ChevronRight, Search, X } from 'lucide-react'
import { useDeferredValue, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { AudiobookAuthorCard, AudiobookCard, AudiobookGenreCard } from '../components/AudiobookMedia'
import { useServers } from '../context/ServerContext'
import { subsonic } from '../lib/subsonic'
import type { Artist, Genre } from '../types'
import { ErrorPanel } from './Home'

const PAGE_SIZE = 40

function Shelf({ title, to, loading, children }: { title: string; to: string; loading: boolean; children: React.ReactNode }) {
  return (
    <section className="media-section">
      <div className="section-heading"><h2>{title}</h2><Link to={to}>See all <ArrowRight /></Link></div>
      <div className="media-row">{loading ? Array.from({ length: 7 }, (_, index) => <div className="media-card-skeleton" key={index} />) : children}</div>
    </section>
  )
}

export function AudiobookHomePage() {
  const { activeServer: server } = useServers()
  const recent = useQuery({ queryKey: ['audiobooks', server!.id, 'recent'], queryFn: ({ signal }) => subsonic.getAudiobooks(server!, 'recent', 16, 0, undefined, signal), staleTime: 0, refetchOnMount: 'always' })
  const authors = useQuery({ queryKey: ['audiobook-authors', server!.id], queryFn: ({ signal }) => subsonic.getAudiobookAuthors(server!, signal) })
  const genres = useQuery({ queryKey: ['audiobook-genres', server!.id], queryFn: ({ signal }) => subsonic.getAudiobookGenres(server!, signal) })
  const newest = useQuery({ queryKey: ['audiobooks', server!.id, 'newest'], queryFn: ({ signal }) => subsonic.getAudiobooks(server!, 'newest', 16, 0, undefined, signal) })
  const error = recent.error ?? authors.error ?? genres.error ?? newest.error
  const retry = () => { void recent.refetch(); void authors.refetch(); void genres.refetch(); void newest.refetch() }

  return (
    <div className="page home-page audiobook-home">
      {error && <ErrorPanel error={error} retry={retry} />}
      <Shelf title="Recently played" to="/audiobooks/all" loading={recent.isLoading}>{recent.data?.map((book) => <AudiobookCard book={book} key={book.id} />)}</Shelf>
      <Shelf title="Across your library" to="/audiobooks/authors" loading={authors.isLoading}>{authors.data?.slice(0, 16).map((author) => <AudiobookAuthorCard author={author} key={author.id} />)}</Shelf>
      <Shelf title="Pick a genre" to="/audiobooks/genres" loading={genres.isLoading}>{genres.data?.slice(0, 16).map((genre) => <AudiobookGenreCard genre={genre} key={genre.value} />)}</Shelf>
      <Shelf title="New to the shelf" to="/audiobooks/all" loading={newest.isLoading}>{newest.data?.map((book) => <AudiobookCard book={book} key={book.id} />)}</Shelf>
    </div>
  )
}

function Pagination({ page, hasNext, busy, label, onPage }: { page: number; hasNext: boolean; busy: boolean; label: string; onPage: (page: number) => void }) {
  return (
    <nav className="pagination" aria-label={label}>
      <button className="button button--secondary" type="button" onClick={() => onPage(page - 1)} disabled={page === 0 || busy}><ChevronLeft /> Previous</button>
      <span>Page {page + 1}</span>
      <button className="button button--secondary" type="button" onClick={() => onPage(page + 1)} disabled={!hasNext || busy}>Next <ChevronRight /></button>
    </nav>
  )
}

export function AudiobooksPage() {
  const { activeServer: server } = useServers()
  const [page, setPage] = useState(0)
  const books = useQuery({
    queryKey: ['audiobooks', server!.id, 'alphabetical', page],
    queryFn: ({ signal }) => subsonic.getAudiobooks(server!, 'alphabeticalByName', PAGE_SIZE + 1, page * PAGE_SIZE, undefined, signal),
    placeholderData: keepPreviousData,
  })
  const visible = books.data?.slice(0, PAGE_SIZE) ?? []
  return (
    <div className="page library-page">
      <div className="library-heading"><div><p className="eyebrow">Library</p><h1>Audiobooks</h1><span>Alphabetical collection</span></div></div>
      {books.error && <ErrorPanel error={books.error} retry={() => void books.refetch()} />}
      <div className="media-grid">{visible.map((book) => <AudiobookCard book={book} key={book.id} />)}</div>
      {books.isLoading && <div className="loading-copy">Opening the audiobook shelves...</div>}
      <Pagination page={page} hasNext={(books.data?.length ?? 0) > PAGE_SIZE} busy={books.isFetching} label="Audiobook pages" onPage={setPage} />
    </div>
  )
}

function PagedIndex<T>({ title, noun, items, render }: { title: string; noun: string; items: T[]; render: (item: T) => React.ReactNode }) {
  const [page, setPage] = useState(0)
  const visible = items.slice(page * PAGE_SIZE, (page + 1) * PAGE_SIZE)
  return (
    <>
      <div className="library-heading"><div><p className="eyebrow">Library</p><h1>{title}</h1><span>{items.length} in your collection</span></div></div>
      <div className={`media-grid ${noun === 'genre' ? 'genre-grid' : ''}`}>{visible.map(render)}</div>
      <Pagination page={page} hasNext={(page + 1) * PAGE_SIZE < items.length} busy={false} label={`${title} pages`} onPage={setPage} />
    </>
  )
}

export function AudiobookAuthorsPage() {
  const { activeServer: server } = useServers()
  const authors = useQuery({ queryKey: ['audiobook-authors', server!.id], queryFn: ({ signal }) => subsonic.getAudiobookAuthors(server!, signal) })
  return <div className="page library-page">{authors.error && <ErrorPanel error={authors.error} retry={() => void authors.refetch()} />}{authors.isLoading ? <div className="loading-copy">Opening the author index...</div> : <PagedIndex<Artist> title="Authors" noun="author" items={authors.data ?? []} render={(author) => <AudiobookAuthorCard author={author} key={author.id} />} />}</div>
}

export function AudiobookGenresPage() {
  const { activeServer: server } = useServers()
  const genres = useQuery({ queryKey: ['audiobook-genres', server!.id], queryFn: ({ signal }) => subsonic.getAudiobookGenres(server!, signal) })
  return <div className="page library-page">{genres.error && <ErrorPanel error={genres.error} retry={() => void genres.refetch()} />}{genres.isLoading ? <div className="loading-copy">Opening the genre index...</div> : <PagedIndex<Genre> title="Genres" noun="genre" items={genres.data ?? []} render={(genre) => <AudiobookGenreCard genre={genre} key={genre.value} />} />}</div>
}

export function AudiobookAuthorPage() {
  const { authorId = '' } = useParams()
  const { activeServer: server } = useServers()
  const navigate = useNavigate()
  const [page, setPage] = useState(0)
  const author = useQuery({
    queryKey: ['audiobook-author', server!.id, authorId, page],
    queryFn: ({ signal }) => subsonic.getAudiobookAuthor(server!, authorId, PAGE_SIZE + 1, page * PAGE_SIZE, signal),
    placeholderData: keepPreviousData,
  })
  const books = author.data?.album ?? []
  return (
    <div className="page detail-page">
      <button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button>
      {author.error && <ErrorPanel error={author.error} retry={() => void author.refetch()} />}
      {!author.data ? <div className="loading-copy">Finding this author...</div> : <><header className="artist-hero"><div><p className="eyebrow">Author</p><h1>{author.data.name}</h1><p>{author.data.albumCount ?? books.length} books</p></div></header><div className="media-grid">{books.slice(0, PAGE_SIZE).map((book) => <AudiobookCard book={book} key={book.id} />)}</div><Pagination page={page} hasNext={books.length > PAGE_SIZE} busy={author.isFetching} label="Author book pages" onPage={setPage} /></>}
    </div>
  )
}

export function AudiobookGenrePage() {
  const { genreName = '' } = useParams()
  const { activeServer: server } = useServers()
  const navigate = useNavigate()
  const [page, setPage] = useState(0)
  const books = useQuery({
    queryKey: ['audiobook-genre', server!.id, genreName, page],
    queryFn: ({ signal }) => subsonic.getAudiobooks(server!, 'byGenre', PAGE_SIZE + 1, page * PAGE_SIZE, genreName, signal),
    placeholderData: keepPreviousData,
  })
  return (
    <div className="page detail-page">
      <button className="back-button" type="button" onClick={() => navigate(-1)}><ChevronLeft /> Back</button>
      <header className="artist-hero"><div><p className="eyebrow">Genre</p><h1>{genreName === '__audiobook_uncategorized__' ? 'Uncategorized' : genreName}</h1><p>{Math.min(books.data?.length ?? 0, PAGE_SIZE)} books on this page</p></div></header>
      {books.error && <ErrorPanel error={books.error} retry={() => void books.refetch()} />}
      <div className="media-grid">{books.data?.slice(0, PAGE_SIZE).map((book) => <AudiobookCard book={book} key={book.id} />)}</div>
      {books.isLoading && <div className="loading-copy">Finding books in this genre...</div>}
      <Pagination page={page} hasNext={(books.data?.length ?? 0) > PAGE_SIZE} busy={books.isFetching} label="Genre book pages" onPage={setPage} />
    </div>
  )
}

export function AudiobookSearchPage() {
  const { activeServer: server } = useServers()
  const [query, setQuery] = useState('')
  const deferredQuery = useDeferredValue(query.trim())
  const [page, setPage] = useState(0)
  const results = useQuery({
    queryKey: ['audiobook-search', server!.id, deferredQuery, page],
    queryFn: ({ signal }) => subsonic.searchAudiobooks(server!, deferredQuery, PAGE_SIZE + 1, page * PAGE_SIZE, signal),
    enabled: deferredQuery.length >= 2,
    placeholderData: keepPreviousData,
  })
  const updateQuery = (value: string) => { setQuery(value); setPage(0) }
  return (
    <div className="page search-page">
      <div className="search-box"><Search aria-hidden="true" /><input autoFocus value={query} onChange={(event) => updateQuery(event.target.value)} placeholder="Titles and authors" aria-label="Search audiobooks" />{query && <button type="button" onClick={() => updateQuery('')} aria-label="Clear search"><X /></button>}</div>
      {query.length < 2 && <div className="search-prompt"><span>⌁</span><h1>Find your next story.</h1><p>Search across your audiobook shelf.</p></div>}
      {results.isLoading && <div className="loading-copy">Searching your shelves...</div>}
      {results.error && <ErrorPanel error={results.error} retry={() => void results.refetch()} />}
      {results.data && !results.data.length && <div className="empty-state"><h2>No matches</h2><p>Try a different title or author.</p></div>}
      {!!results.data?.length && <><section className="result-section"><h2>Audiobooks</h2><div className="media-grid compact-grid">{results.data.slice(0, PAGE_SIZE).map((book) => <AudiobookCard book={book} key={book.id} />)}</div></section><Pagination page={page} hasNext={results.data.length > PAGE_SIZE} busy={results.isFetching} label="Search result pages" onPage={setPage} /></>}
    </div>
  )
}
