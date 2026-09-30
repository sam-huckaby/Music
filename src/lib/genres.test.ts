import { describe, expect, it } from 'vitest'
import { genreColor, genreInitials, mergeGenreResults, pickHomeGenres, rankMatchingGenres } from './genres'
import type { Genre } from '../types'

const genre = (value: string): Genre => ({ value, albumCount: 1, songCount: 2 })

describe('genre helpers', () => {
  it('uses the first alphanumeric character of each word for initials', () => {
    expect(genreInitials('R&B / neo-soul')).toBe('RBNS')
    expect(genreInitials('  2 tone  ')).toBe('2T')
  })

  it('assigns stable colors case-insensitively', () => {
    expect(genreColor('Ambient')).toBe(genreColor('ambient'))
    expect(genreColor('Ambient')).toMatch(/^#[0-9a-f]{6}$/)
  })

  it('orders recent unique genres first and fills alphabetically', () => {
    const genres = ['Zouk', 'Ambient', 'Rock', 'Blues'].map(genre)
    expect(pickHomeGenres([
      { id: '1', name: 'One', genre: 'rock' },
      { id: '2', name: 'Two', genres: [{ name: 'Blues' }, { name: 'Rock' }] },
    ], genres).map((item) => item.value)).toEqual(['Rock', 'Blues', 'Ambient', 'Zouk'])
  })

  it('ranks exact, prefix, then contains matches and caps the result', () => {
    const genres = ['Post Rock', 'Rock', 'Rockabilly', 'Hard Rock', 'Rocksteady', 'Folk Rock'].map(genre)
    expect(rankMatchingGenres(genres, 'rock', 5).map((item) => item.value)).toEqual([
      'Rock', 'Rockabilly', 'Rocksteady', 'Folk Rock', 'Hard Rock',
    ])
  })

  it('keeps direct results first and deduplicates augmented IDs', () => {
    const merged = mergeGenreResults(
      { artist: [{ id: 'artist', name: 'Artist' }], album: [{ id: 'direct', name: 'Direct' }], song: [{ id: 'song', title: 'Direct song' }] },
      [{ albums: [{ id: 'direct', name: 'Duplicate' }, { id: 'extra', name: 'Extra' }], songs: [{ id: 'song', title: 'Duplicate' }, { id: 'extra-song', title: 'Extra song' }] }],
    )
    expect(merged.album.map((album) => album.name)).toEqual(['Direct', 'Extra'])
    expect(merged.song.map((song) => song.title)).toEqual(['Direct song', 'Extra song'])
    expect(merged.artist).toHaveLength(1)
  })
})
