import { useEffect, useId, useRef, useState, type ReactNode } from 'react'
import { Ellipsis } from 'lucide-react'
import { createPortal } from 'react-dom'

export interface ActionMenuItem {
  label: string
  icon?: ReactNode
  disabled?: boolean
  danger?: boolean
  onSelect: () => void
}

export function ActionMenu({ label, items }: { label: string; items: ActionMenuItem[] }) {
  const id = useId()
  const triggerRef = useRef<HTMLButtonElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  const [position, setPosition] = useState({ top: 0, left: 0 })

  const openMenu = () => {
    const rect = triggerRef.current?.getBoundingClientRect()
    if (!rect) return
    const width = 190
    const height = items.length * 44 + 12
    const left = Math.min(window.innerWidth - width - 8, Math.max(8, rect.right - width))
    const top = rect.bottom + height + 6 <= window.innerHeight
      ? rect.bottom + 6
      : Math.max(8, rect.top - height - 6)
    setPosition({ top, left })
    setOpen(true)
  }

  useEffect(() => {
    if (!open) return
    menuRef.current?.querySelector<HTMLButtonElement>('button:not(:disabled)')?.focus()

    const closeForOutsideClick = (event: PointerEvent) => {
      const target = event.target as Node
      if (!menuRef.current?.contains(target) && !triggerRef.current?.contains(target)) setOpen(false)
    }
    const closeForKey = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      setOpen(false)
      triggerRef.current?.focus()
    }
    const close = () => setOpen(false)
    document.addEventListener('pointerdown', closeForOutsideClick)
    document.addEventListener('keydown', closeForKey)
    window.addEventListener('resize', close)
    window.addEventListener('scroll', close, true)
    return () => {
      document.removeEventListener('pointerdown', closeForOutsideClick)
      document.removeEventListener('keydown', closeForKey)
      window.removeEventListener('resize', close)
      window.removeEventListener('scroll', close, true)
    }
  }, [open])

  return (
    <>
      <button
        ref={triggerRef}
        className="icon-button action-menu-trigger"
        type="button"
        aria-label={label}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? id : undefined}
        onClick={() => open ? setOpen(false) : openMenu()}
      >
        <Ellipsis />
      </button>
      {open && createPortal(
        <div ref={menuRef} id={id} className="action-menu" role="menu" style={position}>
          {items.map((item) => (
            <button
              type="button"
              role="menuitem"
              className={item.danger ? 'danger' : undefined}
              disabled={item.disabled}
              key={item.label}
              onClick={() => {
                item.onSelect()
                setOpen(false)
                triggerRef.current?.focus()
              }}
            >
              {item.icon}
              <span>{item.label}</span>
            </button>
          ))}
        </div>,
        document.body,
      )}
    </>
  )
}
