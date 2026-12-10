import { useEffect, useRef, useState, type CSSProperties } from 'react'

const systemTimeFormatter = new Intl.DateTimeFormat(undefined, {
  hour: 'numeric',
  minute: '2-digit',
})

export function SystemTime({ className = 'now-clock' }: { className?: string }) {
  const [now, setNow] = useState(() => new Date())

  useEffect(() => {
    let interval = 0
    const timeout = window.setTimeout(() => {
      setNow(new Date())
      interval = window.setInterval(() => setNow(new Date()), 60_000)
    }, 60_000 - Date.now() % 60_000)

    return () => {
      window.clearTimeout(timeout)
      window.clearInterval(interval)
    }
  }, [])

  return <time className={className} dateTime={now.toISOString()}>{systemTimeFormatter.format(now)}</time>
}

export function MarqueeTitle({ title }: { title: string }) {
  const viewportRef = useRef<HTMLHeadingElement>(null)
  const titleRef = useRef<HTMLSpanElement>(null)
  const [overflowing, setOverflowing] = useState(false)
  const [duration, setDuration] = useState(12)

  useEffect(() => {
    const measure = () => {
      const viewport = viewportRef.current
      const text = titleRef.current
      if (!viewport || !text) return
      setOverflowing(text.scrollWidth > viewport.clientWidth)
      setDuration(Math.max(12, text.scrollWidth / 35))
    }

    measure()
    if (typeof ResizeObserver === 'undefined') {
      window.addEventListener('resize', measure)
      return () => window.removeEventListener('resize', measure)
    }
    const observer = new ResizeObserver(measure)
    observer.observe(viewportRef.current!)
    observer.observe(titleRef.current!)
    return () => observer.disconnect()
  }, [title])

  return (
    <h1 ref={viewportRef} title={title} className={overflowing ? 'now-title is-overflowing' : 'now-title'}>
      <span className="now-title-track" style={{ '--marquee-duration': `${duration}s` } as CSSProperties}>
        <span ref={titleRef}>{title}</span>
        {overflowing && <span aria-hidden="true">{title}</span>}
      </span>
    </h1>
  )
}
