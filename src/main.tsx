import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import './index.css'
import App from './App.tsx'
import { ServerProvider } from './context/ServerContext.tsx'
import { PlayerProvider } from './context/PlayerContext.tsx'
import { PreferencesProvider } from './context/PreferencesContext.tsx'

const queryClient = new QueryClient({
  defaultOptions: { queries: { staleTime: 60_000, gcTime: 90_000, retry: 1, refetchOnWindowFocus: false } },
})

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <QueryClientProvider client={queryClient}>
        <PreferencesProvider>
          <ServerProvider>
            <PlayerProvider>
              <App />
            </PlayerProvider>
          </ServerProvider>
        </PreferencesProvider>
      </QueryClientProvider>
    </BrowserRouter>
  </StrictMode>,
)
