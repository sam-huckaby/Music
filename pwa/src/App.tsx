import { Navigate, Route, Routes } from 'react-router-dom'
import { ArtistsPage } from '../../src/pages/Artists'
import { ArtistPage } from '../../src/pages/Artist'
import { AlbumsPage } from '../../src/pages/Albums'
import { GenresPage } from '../../src/pages/Genres'
import { GenrePage } from '../../src/pages/Genre'
import { PwaPlaylistDetailPage, PwaPlaylistEditorPage, PwaPlaylistsPage } from './playlists'
import {
  AudiobookAuthorsPage, AudiobookAuthorPage, AudiobookGenresPage, AudiobookGenrePage,
  AudiobookHomePage, AudiobookSearchPage, AudiobooksPage,
} from '../../src/pages/Audiobooks'
import { useServers } from '../../src/context/ServerContext'
import { Shell, Setup, Library, Settings, MusicSearch, OfflineLibrary, OfflineArtists, OfflineArtist, OfflineGenres, OfflineGenre, MusicHome, AlbumDetail, NowPlaying } from './screens'
import { BookDetail } from './books'
import { ResolveArtist } from './artist-links'

function Protected() {
  return useServers().activeServer ? <Shell /> : <Navigate to="/setup" replace />
}

export default function App() {
  return <Routes>
    <Route path="/setup" element={<Setup />} />
    <Route element={<Protected />}>
      <Route index element={<MusicHome />} />
      <Route path="library" element={<Library />} />
      <Route path="artists" element={<ArtistsPage />} />
      <Route path="artists/resolve/:artistName" element={<ResolveArtist />} />
      <Route path="artists/:artistId" element={<ArtistPage />} />
      <Route path="albums" element={<AlbumsPage />} />
      <Route path="albums/:albumId" element={<AlbumDetail />} />
      <Route path="genres" element={<GenresPage />} />
      <Route path="genres/:genreName" element={<GenrePage />} />
      <Route path="playlists" element={<PwaPlaylistsPage />} />
      <Route path="playlists/new" element={<PwaPlaylistEditorPage />} />
      <Route path="playlists/:playlistId/edit" element={<PwaPlaylistEditorPage />} />
      <Route path="playlists/:playlistId" element={<PwaPlaylistDetailPage />} />
      <Route path="search" element={<MusicSearch />} />
      <Route path="settings" element={<Settings />} />
      <Route path="downloads" element={<OfflineLibrary />} />
      <Route path="downloads/artists" element={<OfflineArtists />} />
      <Route path="downloads/artists/:artistId" element={<OfflineArtist />} />
      <Route path="downloads/genres" element={<OfflineGenres />} />
      <Route path="downloads/genres/:genreName" element={<OfflineGenre />} />
      <Route path="now-playing" element={<NowPlaying />} />
      <Route path="audiobooks" element={<AudiobookHomePage />} />
      <Route path="audiobooks/library" element={<Library />} />
      <Route path="audiobooks/all" element={<AudiobooksPage />} />
      <Route path="audiobooks/search" element={<AudiobookSearchPage />} />
      <Route path="audiobooks/settings" element={<Settings />} />
      <Route path="audiobooks/authors" element={<AudiobookAuthorsPage />} />
      <Route path="audiobooks/authors/:authorId" element={<AudiobookAuthorPage />} />
      <Route path="audiobooks/genres" element={<AudiobookGenresPage />} />
      <Route path="audiobooks/genres/:genreName" element={<AudiobookGenrePage />} />
      <Route path="audiobooks/:bookId" element={<BookDetail />} />
    </Route>
    <Route path="*" element={<Navigate to="/" replace />} />
  </Routes>
}
