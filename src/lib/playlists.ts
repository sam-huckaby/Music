import { genreColor } from './genres'

export function playlistInitials(name: string) {
  return (name.match(/[\p{L}\p{N}]+/gu) ?? []).slice(0, 3).map((word) => Array.from(word)[0]).join('').toLocaleUpperCase() || '?'
}

export function playlistPreview(name: string) {
  return Array.from(name).length > 16 ? `${Array.from(name).slice(0, 15).join('')}…` : name
}

export const playlistColor = genreColor
