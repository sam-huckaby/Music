import { createContext } from 'react'

export const ArtistHrefContext = createContext((name: string, id?: string) =>
  id ? `/artists/${encodeURIComponent(id)}` : `/search?artist=${encodeURIComponent(name)}`)
