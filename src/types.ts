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
  name?: string
  songCount: number
  albumCount: number
}

export interface Playlist {
  id: string
  name: string
  songCount: number
  duration?: number
  owner?: string
  public?: boolean
  readonly?: boolean
}

export interface PlaylistDetail extends Playlist {
  entry?: Song[]
}

export interface AudiobookProgress {
  albumId: string
  trackId: string
  positionMs: number
  completed: boolean
  updatedAt?: string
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
  embeddedChapter?: EmbeddedChapter[]
  bookGroup?: BookGroup[]
}

export interface EmbeddedChapter {
  id: string
  trackId: string
  title: string
  startMs: number
  endMs: number
}

export interface BookGroup {
  id: string
  trackId: string
  title: string
  startMs: number
  endMs: number
  chapterIds: string[]
}

export interface SearchResults {
  artist: Artist[]
  album: Album[]
  song: Song[]
}
