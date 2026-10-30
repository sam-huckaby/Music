import { describe, expect, it } from 'vitest'
import { playlistInitials, playlistPreview } from './playlists'

describe('playlist display', () => {
  it('uses no more than the first three word initials', () => {
    expect(playlistInitials('  late night driving songs ')).toBe('LND')
    expect(playlistInitials('r&b')).toBe('RB')
    expect(playlistInitials('')).toBe('?')
  })

  it('only shortens names longer than sixteen characters', () => {
    expect(playlistPreview('1234567890123456')).toBe('1234567890123456')
    expect(playlistPreview('12345678901234567')).toBe('123456789012345…')
  })
})
