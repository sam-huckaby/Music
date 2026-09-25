import { describe, expect, it } from 'vitest'
import { visualizations } from './visualizations'

describe('visualizations', () => {
  it('exposes the cover and bundled night woods options', () => {
    expect(visualizations.map((visualization) => visualization.id)).toEqual(['cover', 'night-woods'])
    expect(visualizations[1]).toMatchObject({ kind: 'video', label: 'Steven and Alex in the Night Woods' })
    expect(visualizations[1].source).toMatch(/night-woods\.mp4$/)
  })
})
