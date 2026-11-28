/* oxlint-disable react/incompatible-library */
import { useRef, useState, type PointerEvent as ReactPointerEvent } from 'react'
import { useVirtualizer, type VirtualItem } from '@tanstack/react-virtual'
import { ArrowDown, ArrowUp, ChevronRight, ListMusic, Repeat, Shuffle, Trash2 } from 'lucide-react'
import { useQueuePlayer } from '../context/PlayerContext'
import { isLeftSwipe } from '../lib/gesture'
import type { Song } from '../types'
import { ActionMenu } from './ActionMenu'
import { Artwork } from './Artwork'
import { PlaylistPicker } from './PlaylistPicker'

export function QueuePanel({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { queue, queueOccurrenceIds, queueIndex, pendingCount, repeatEnabled, shuffleEnabled, toggleRepeat, toggleShuffle, playQueueIndex, removeFromQueue, moveInQueue } = useQueuePlayer()
  const upcoming = queue.slice(queueIndex + 1)
  const totalUpcoming = upcoming.length + pendingCount
  const listRef = useRef<HTMLOListElement>(null)
  const virtualized = upcoming.length > 60
  const virtualizer = useVirtualizer({
    count: virtualized ? upcoming.length : 0,
    getScrollElement: () => listRef.current,
    estimateSize: () => 58,
    overscan: 6,
  })
  const rows = virtualized
    ? virtualizer.getVirtualItems().map((row) => ({ offset: row.index, row }))
    : upcoming.map((_, offset) => ({ offset, row: null }))

  return (
    <aside className={`queue-panel ${open ? 'is-open' : ''}`} aria-label="Play queue">
      <div className="queue-heading">
        <div><p className="eyebrow">Up next</p><span>{totalUpcoming} {totalUpcoming === 1 ? 'track' : 'tracks'}{pendingCount > 0 ? ` · next ${upcoming.length} shown` : ''}</span></div>
        <div className="queue-modes">
          <button className="mode-button icon-button" type="button" onClick={toggleRepeat} aria-label={repeatEnabled ? 'Disable repeat' : 'Enable repeat'} aria-pressed={repeatEnabled}><Repeat /></button>
          <button className="mode-button icon-button" type="button" onClick={toggleShuffle} aria-label={shuffleEnabled ? 'Disable shuffle' : 'Enable shuffle'} aria-pressed={shuffleEnabled}><Shuffle /></button>
        </div>
        <button className="queue-close icon-button" type="button" onClick={onClose} aria-label="Close queue" autoFocus={open}>
          <ChevronRight />
        </button>
      </div>
      {queue[queueIndex] && <CurrentQueueRow song={queue[queueIndex]} />}
      {!!upcoming.length && <ol ref={listRef} className={virtualized ? 'queue-list--virtual' : undefined}>
        {virtualized && <li className="queue-list-size" aria-hidden="true" style={{ height: virtualizer.getTotalSize() }} />}
        {rows.map(({ offset, row }) => {
          const song = upcoming[offset]
          const index = queueIndex + offset + 1
          return (
            <UpcomingQueueRow
              key={queueOccurrenceIds[index]}
              song={song}
              index={index}
              virtualRow={row}
              measureElement={row ? virtualizer.measureElement : undefined}
              first={index === queueIndex + 1}
              last={index === queue.length - 1}
              onPlay={() => playQueueIndex(index)}
              onRemove={() => removeFromQueue(index)}
              onMove={(direction) => moveInQueue(index, direction)}
            />
          )
        })}
      </ol>}
      {!upcoming.length && <div className="queue-empty"><ListMusic /><p>Nothing else queued.</p></div>}
    </aside>
  )
}

function CurrentQueueRow({ song }: { song: Song }) {
  return (
    <div className="queue-item current" aria-current="true">
      <div className="queue-row">
        <span className="queue-position">Now</span>
        <span className="queue-artwork"><Artwork coverArt={song.coverArt ?? song.albumId} alt="" size={128} /></span>
        <span className="queue-copy"><strong>{song.title}</strong><small>{song.artist}</small></span>
      </div>
    </div>
  )
}

function UpcomingQueueRow({
  song,
  index,
  first,
  last,
  onPlay,
  onRemove,
  onMove,
  virtualRow,
  measureElement,
}: {
  song: Song
  index: number
  first: boolean
  last: boolean
  onPlay: () => void
  onRemove: () => void
  onMove: (direction: -1 | 1) => void
  virtualRow: VirtualItem | null
  measureElement?: (node: Element | null) => void
}) {
  const swipeStart = useRef<{ x: number; y: number; pointerId: number } | null>(null)
  const suppressClick = useRef(false)
  const [offset, setOffset] = useState(0)
  const [pickPlaylist, setPickPlaylist] = useState(false)

  const startSwipe = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (event.pointerType === 'mouse' || (event.target as HTMLElement).closest('.action-menu-trigger')) return
    swipeStart.current = { x: event.clientX, y: event.clientY, pointerId: event.pointerId }
    suppressClick.current = false
    event.currentTarget.setPointerCapture(event.pointerId)
  }

  const moveSwipe = (event: ReactPointerEvent<HTMLDivElement>) => {
    const start = swipeStart.current
    if (!start || start.pointerId !== event.pointerId) return
    const distanceX = event.clientX - start.x
    const distanceY = event.clientY - start.y
    if (distanceX < 0 && Math.abs(distanceX) > Math.abs(distanceY)) {
      setOffset(Math.max(-104, distanceX))
      if (distanceX < -8) suppressClick.current = true
    }
  }

  const finishSwipe = (event: ReactPointerEvent<HTMLDivElement>) => {
    const start = swipeStart.current
    swipeStart.current = null
    if (!start || start.pointerId !== event.pointerId) return setOffset(0)
    if (event.currentTarget.hasPointerCapture(event.pointerId)) event.currentTarget.releasePointerCapture(event.pointerId)
    const remove = isLeftSwipe(start, { x: event.clientX, y: event.clientY })
    setOffset(0)
    if (remove) onRemove()
    else if (suppressClick.current) window.setTimeout(() => { suppressClick.current = false }, 0)
  }

  const cancelSwipe = () => {
    swipeStart.current = null
    suppressClick.current = false
    setOffset(0)
  }

  return (
    <li
      className="queue-item"
      data-index={virtualRow?.index}
      ref={measureElement}
      style={virtualRow ? { position: 'absolute', width: '100%', transform: `translateY(${virtualRow.start}px)` } : undefined}
    >
      <span className="queue-remove-hint" aria-hidden="true"><Trash2 /> Remove</span>
      <div
        className={`queue-row ${offset ? 'is-swiping' : ''}`}
        style={{ transform: `translateX(${offset}px)` }}
        onPointerDown={startSwipe}
        onPointerMove={moveSwipe}
        onPointerUp={finishSwipe}
        onPointerCancel={cancelSwipe}
      >
        <button
          className="queue-track"
          type="button"
          onClick={(event) => {
            if (suppressClick.current) {
              suppressClick.current = false
              event.preventDefault()
              return
            }
            onPlay()
          }}
        >
          <span className="queue-position">{index + 1}</span>
          <span className="queue-artwork"><Artwork coverArt={song.coverArt ?? song.albumId} alt="" size={128} /></span>
          <span className="queue-copy"><strong>{song.title}</strong><small>{song.artist}</small></span>
        </button>
        <ActionMenu
          label={`Queue options for ${song.title}`}
          items={[
            { label: 'Add to playlist', icon: <ListMusic />, onSelect: () => setPickPlaylist(true) },
            { label: 'Remove', icon: <Trash2 />, danger: true, onSelect: onRemove },
            { label: 'Move up', icon: <ArrowUp />, disabled: first, onSelect: () => onMove(-1) },
            { label: 'Move down', icon: <ArrowDown />, disabled: last, onSelect: () => onMove(1) },
          ]}
        />
        {pickPlaylist && <PlaylistPicker song={song} onClose={() => setPickPlaylist(false)} />}
      </div>
    </li>
  )
}
