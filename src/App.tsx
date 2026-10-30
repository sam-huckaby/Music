import { Navigate, Route, Routes } from 'react-router-dom'
import { Layout } from './components/Layout'
import { useServers } from './context/ServerContext'
import { AlbumPage } from './pages/Album'
import { AlbumsPage } from './pages/Albums'
import { ArtistPage } from './pages/Artist'
import { ArtistsPage } from './pages/Artists'
import { HomePage } from './pages/Home'
import { GenrePage } from './pages/Genre'
import { GenresPage } from './pages/Genres'
import { NowPlayingPage } from './pages/NowPlaying'
import { SearchPage } from './pages/Search'
import { SettingsPage } from './pages/Settings'
import { SetupPage } from './pages/Setup'
import { PlaylistDetailPage, PlaylistEditorPage, PlaylistsPage } from './pages/Playlists'
import { AudiobookPage } from './pages/Audiobook'
import {
  AudiobookAuthorPage,
  AudiobookAuthorsPage,
  AudiobookGenrePage,
  AudiobookGenresPage,
  AudiobookHomePage,
  AudiobookSearchPage,
  AudiobooksPage,
} from './pages/Audiobooks'

function ProtectedLayout() {
  const { activeServer } = useServers()
  return activeServer ? <Layout /> : <Navigate to="/setup" replace />
}

export default function App() {
  return (
    <Routes>
      <Route path="/setup" element={<SetupPage />} />
      <Route element={<ProtectedLayout />}>
        <Route index element={<HomePage />} />
        <Route path="search" element={<SearchPage />} />
        <Route path="artists" element={<ArtistsPage />} />
        <Route path="artists/:artistId" element={<ArtistPage />} />
        <Route path="albums" element={<AlbumsPage />} />
        <Route path="albums/:albumId" element={<AlbumPage />} />
        <Route path="genres" element={<GenresPage />} />
        <Route path="genres/:genreName" element={<GenrePage />} />
        <Route path="playlists" element={<PlaylistsPage />} />
        <Route path="playlists/new" element={<PlaylistEditorPage />} />
        <Route path="playlists/:playlistId/edit" element={<PlaylistEditorPage />} />
        <Route path="playlists/:playlistId" element={<PlaylistDetailPage />} />
        <Route path="now-playing" element={<NowPlayingPage />} />
        <Route path="settings" element={<SettingsPage />} />
        <Route path="audiobooks" element={<AudiobookHomePage />} />
        <Route path="audiobooks/search" element={<AudiobookSearchPage />} />
        <Route path="audiobooks/settings" element={<SettingsPage />} />
        <Route path="audiobooks/authors" element={<AudiobookAuthorsPage />} />
        <Route path="audiobooks/authors/:authorId" element={<AudiobookAuthorPage />} />
        <Route path="audiobooks/all" element={<AudiobooksPage />} />
        <Route path="audiobooks/genres" element={<AudiobookGenresPage />} />
        <Route path="audiobooks/genres/:genreName" element={<AudiobookGenrePage />} />
        <Route path="audiobooks/:bookId" element={<AudiobookPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
