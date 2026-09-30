export interface ServerProfile {
  id: string
  name: string
  url: string
  username: string
  password: string
  maxBitRate?: number
}

export interface Artist {
  id: string
  name: string
  albumCount?: number
  coverArt?: string
  starred?: string
}

export interface Album {
  id: string
  name: string
  artist?: string
  artistId?: string
  coverArt?: string
  songCount?: number
  duration?: number
  year?: number
  releaseDate?: ItemDate
  originalReleaseDate?: ItemDate
  genre?: string
  genres?: Array<{ name: string }>
  starred?: string
}

export interface Genre {
  value: string
  songCount: number
  albumCount: number
}

export interface Song {
  id: string
  title: string
  album?: string
  albumId?: string
  artist?: string
  artistId?: string
  artists?: ArtistReference[]
  albumArtists?: ArtistReference[]
  contributors?: Contributor[]
  coverArt?: string
  duration?: number
  year?: number
  track?: number
  discNumber?: number
  suffix?: string
  contentType?: string
}

export interface ArtistReference {
  id: string
  name: string
}

export interface Contributor {
  role: string
  subRole?: string
  artist: ArtistReference
}

export interface ItemDate {
  year: number
  month?: number
  day?: number
}

export interface ArtistDetail extends Artist {
  album?: Album[]
}

export interface AlbumDetail extends Album {
  song?: Song[]
}

export interface SearchResults {
  artist: Artist[]
  album: Album[]
  song: Song[]
}
