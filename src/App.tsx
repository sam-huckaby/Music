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
        <Route path="now-playing" element={<NowPlayingPage />} />
        <Route path="settings" element={<SettingsPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
