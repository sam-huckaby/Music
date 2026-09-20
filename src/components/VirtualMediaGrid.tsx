import { useEffect, useState, type ReactNode } from 'react'
import { useWindowVirtualizer } from '@tanstack/react-virtual'

export function VirtualMediaGrid<T>({
  items,
  getKey,
  renderItem,
}: {
  items: T[]
  getKey: (item: T) => string
  renderItem: (item: T) => ReactNode
}) {
  const [container, setContainer] = useState<HTMLDivElement | null>(null)
  const [width, setWidth] = useState(0)
  const compact = window.innerWidth <= 700
  const shortLandscape = window.innerWidth <= 1100 && window.innerHeight <= 560
  const gap = shortLandscape ? 14 : 18
  const minimumWidth = shortLandscape ? 115 : 145
  const columns = compact ? 2 : Math.max(1, Math.floor((width + gap) / (minimumWidth + gap)))
  const rowCount = Math.ceil(items.length / columns)
  const scrollMargin = container?.offsetTop ?? 0
  const rowHeight = width > 0 ? (width - gap * (columns - 1)) / columns + 67 : minimumWidth + 67
  const virtualizer = useWindowVirtualizer({
    count: rowCount,
    estimateSize: () => rowHeight,
    overscan: 2,
    scrollMargin,
  })

  useEffect(() => {
    if (!container) return
    const observer = new ResizeObserver(([entry]) => setWidth(entry.contentRect.width))
    observer.observe(container)
    return () => observer.disconnect()
  }, [container])

  if (items.length <= 80) {
    return <div className="media-grid">{items.map((item) => <span className="media-grid-cell" key={getKey(item)}>{renderItem(item)}</span>)}</div>
  }

  return (
    <div
      ref={setContainer}
      className="virtual-media-grid"
      style={{ height: virtualizer.getTotalSize() }}
    >
      {virtualizer.getVirtualItems().map((row) => (
        <div
          className="media-grid virtual-media-row"
          data-index={row.index}
          ref={virtualizer.measureElement}
          key={row.key}
          style={{
            gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))`,
            transform: `translateY(${row.start - scrollMargin}px)`,
          }}
        >
          {items.slice(row.index * columns, row.index * columns + columns).map((item) => (
            <span className="media-grid-cell" key={getKey(item)}>{renderItem(item)}</span>
          ))}
        </div>
      ))}
    </div>
  )
}
