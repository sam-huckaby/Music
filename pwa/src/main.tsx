import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { PlayerProvider } from '../../src/context/PlayerContext'
import { PreferencesProvider } from '../../src/context/PreferencesContext'
import { ServerProvider } from '../../src/context/ServerContext'
import { musicSource, OfflineProvider } from './offline'
import { BookProvider, stopActiveBook } from './books'
import { PwaArtistLinks } from './artist-links'
import App from './App'
import '../../src/index.css'
import './style.css'

const client = new QueryClient({
  defaultOptions: { queries: { staleTime: 60_000, gcTime: 90_000, retry: 1, refetchOnWindowFocus: false } },
})

if (import.meta.env.PROD && 'serviceWorker' in navigator) {
  void navigator.serviceWorker.register(`${import.meta.env.BASE_URL}sw.js`, { scope: import.meta.env.BASE_URL })
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter basename={import.meta.env.BASE_URL}>
      <QueryClientProvider client={client}>
        <PreferencesProvider>
          <ServerProvider>
            <OfflineProvider>
              <PlayerProvider sourceUrl={musicSource} mediaSessionControls onMusicStart={stopActiveBook}>
                <BookProvider><PwaArtistLinks><App /></PwaArtistLinks></BookProvider>
              </PlayerProvider>
            </OfflineProvider>
          </ServerProvider>
        </PreferencesProvider>
      </QueryClientProvider>
    </BrowserRouter>
  </StrictMode>,
)
