import { Settings, X } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Artwork } from './Artwork'
import { usePreferences, type VisualizationMode } from '../context/PreferencesContext'
import { visualizations } from '../lib/visualizations'

const timeFormatter = new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit' })

function VisualizationTime() {
  const [now, setNow] = useState(() => new Date())

  useEffect(() => {
    let timer: number
    const tick = () => {
      setNow(new Date())
      timer = window.setTimeout(tick, 60_000 - Date.now() % 60_000)
    }
    timer = window.setTimeout(tick, 60_000 - Date.now() % 60_000)
    const refreshOnReturn = () => { if (!document.hidden) setNow(new Date()) }
    document.addEventListener('visibilitychange', refreshOnReturn)
    return () => {
      window.clearTimeout(timer)
      document.removeEventListener('visibilitychange', refreshOnReturn)
    }
  }, [])

  const time = timeFormatter.formatToParts(now)
    .filter((part) => part.type !== 'dayPeriod')
    .map((part) => part.value).join('').trim()
  return <time className="visualization-time" dateTime={now.toISOString()}>{time}</time>
}

interface VisualizationProps {
  coverArt?: string
  alt: string
  onClose: () => void
}

export function Visualization({ coverArt, alt, onClose }: VisualizationProps) {
  const { visualizationMode, setVisualizationMode, visualizationShowTime, setVisualizationShowTime, coverLayout, setCoverLayout } = usePreferences()
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [videoFailed, setVideoFailed] = useState(false)
  const gearRef = useRef<HTMLButtonElement>(null)
  const onCloseRef = useRef(onClose)
  const selected = visualizations.find((visualization) => visualization.id === visualizationMode) ?? visualizations[0]

  useEffect(() => {
    onCloseRef.current = onClose
  }, [onClose])

  useEffect(() => {
    const closeForKey = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      if (settingsOpen) setSettingsOpen(false)
      else onCloseRef.current()
    }
    document.addEventListener('keydown', closeForKey)
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    return () => {
      document.removeEventListener('keydown', closeForKey)
      document.body.style.overflow = previousOverflow
    }
  }, [settingsOpen])

  useEffect(() => {
    if (settingsOpen) requestAnimationFrame(() => gearRef.current?.focus())
  }, [settingsOpen])

  const choose = (mode: VisualizationMode) => {
    setVideoFailed(false)
    setVisualizationMode(mode)
    setSettingsOpen(false)
  }

  return (
    <div className="visualization" role="dialog" aria-modal="true" aria-label="Fullscreen visualization" onClick={(event) => event.target === event.currentTarget && onClose()}>
      <div className="visualization-stage" aria-live="off" onClick={onClose}>
        {selected.kind === 'video' && !videoFailed ? (
          <video
            className="visualization-media"
            src={selected.source}
            autoPlay
            loop
            muted
            playsInline
            aria-label={selected.label}
            onError={() => setVideoFailed(true)}
          />
        ) : (
          <Artwork className={`visualization-media visualization-media--${coverLayout}`} coverArt={coverArt} alt={alt} size={1400} />
        )}
      </div>
      {visualizationShowTime && <VisualizationTime />}
      <button ref={gearRef} className="visualization-settings icon-button" type="button" aria-label="Visualization settings" onClick={() => setSettingsOpen(true)}>
        <Settings />
      </button>
      {settingsOpen && (
        <div className="visualization-dialog-backdrop" onClick={(event) => event.target === event.currentTarget && setSettingsOpen(false)}>
          <section className="visualization-dialog" role="dialog" aria-modal="true" aria-labelledby="visualization-dialog-title">
            <button className="modal-close icon-button" type="button" aria-label="Close visualization settings" onClick={() => setSettingsOpen(false)}>
              <X />
            </button>
            <p className="eyebrow">Visualization</p>
            <h2 id="visualization-dialog-title">Choose a visual</h2>
            <div className="visualization-options">
              {visualizations.map((visualization) => (
                <button
                  key={visualization.id}
                  className={`visualization-option ${visualization.id === selected.id ? 'is-selected' : ''}`}
                  type="button"
                  aria-pressed={visualization.id === selected.id}
                  onClick={() => choose(visualization.id)}
                >
                  <span>{visualization.label}</span>
                  <small>{visualization.kind === 'video' ? 'Muted looping video' : 'Current album artwork'}</small>
                </button>
              ))}
            </div>
            {selected.kind === 'artwork' && <fieldset className="visualization-cover-layout">
              <legend>Album artwork</legend>
              <label><input type="radio" name="cover-layout" checked={coverLayout === 'fill'} onChange={() => setCoverLayout('fill')} /> Fill screen</label>
              <label><input type="radio" name="cover-layout" checked={coverLayout === 'fit'} onChange={() => setCoverLayout('fit')} /> Fit entire cover</label>
            </fieldset>}
            <label className="visualization-time-toggle"><input type="checkbox" checked={visualizationShowTime} onChange={(event) => setVisualizationShowTime(event.target.checked)} /> Show time</label>
          </section>
        </div>
      )}
    </div>
  )
}
