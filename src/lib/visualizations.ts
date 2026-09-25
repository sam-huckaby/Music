import nightWoodsVideo from '../assets/visualizations/steven-and-alex-in-the-night-woods.mp4'
import type { VisualizationMode } from '../context/PreferencesContext'

export interface VisualizationDefinition {
  id: VisualizationMode
  label: string
  kind: 'artwork' | 'video'
  source?: string
}

export const visualizations: VisualizationDefinition[] = [
  { id: 'cover', label: 'Album cover', kind: 'artwork' },
  { id: 'night-woods', label: 'Steven and Alex in the Night Woods', kind: 'video', source: nightWoodsVideo },
]
