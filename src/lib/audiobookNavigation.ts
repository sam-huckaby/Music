import type { AlbumDetail, Song } from '../types'

export type NavigationChapter = {
  id: string
  track: Song
  title: string
  startMs: number
  endMs: number
  bookTitle?: string
}

// Keep the server's file list intact. Embedded chapters seek within a file;
// separate-file books retain their existing one-file-per-chapter behavior.
export function audiobookNavigation(book: AlbumDetail): NavigationChapter[] {
  return (book.song ?? []).flatMap((track) => {
    const markers = (book.embeddedChapter ?? []).filter((chapter) => chapter.trackId === track.id)
    if (!markers.length) return [{ id: track.id, track, title: track.title, startMs: 0, endMs: (track.duration ?? 0) * 1000 }]
    return markers.map((marker) => ({
      ...marker, track,
      bookTitle: (book.bookGroup ?? []).find((group) => group.trackId === track.id && group.chapterIds?.includes(marker.id))?.title,
    }))
  })
}

export function navigationIndex(chapters: NavigationChapter[], trackId: string | undefined, positionMs: number): number {
  const at = chapters.findLastIndex((chapter) => chapter.track.id === trackId && chapter.startMs <= positionMs)
  return at >= 0 ? at : Math.max(0, chapters.findIndex((chapter) => chapter.track.id === trackId))
}

// Playback and saved progress remain file-relative; only the UI uses this window.
export function chapterPosition(
  chapter: Pick<NavigationChapter, 'startMs' | 'endMs'> | undefined,
  filePositionMs: number,
  fileDurationMs: number,
) {
  const startMs = Math.max(0, chapter?.startMs ?? 0)
  const declaredEnd = chapter && chapter.endMs > startMs ? chapter.endMs : fileDurationMs
  const endMs = fileDurationMs > 0 ? Math.min(declaredEnd, fileDurationMs) : declaredEnd
  const durationMs = Math.max(0, endMs - startMs)
  return {
    startMs,
    durationMs,
    positionMs: Math.min(durationMs, Math.max(0, filePositionMs - startMs)),
  }
}
