import type { ItemDate } from '../types'

function validYear(value: number | undefined): value is number {
  return Number.isInteger(value) && value! > 0
}

export function formatReleaseDate(
  date: Partial<ItemDate> | undefined,
  fallbackYear: number | undefined,
) {
  const fallback = validYear(fallbackYear) ? fallbackYear : undefined
  const year = validYear(date?.year) ? date.year : fallback
  if (!year) return ''

  const month = date?.month
  if (!Number.isInteger(month) || month! < 1 || month! > 12) return String(year)

  const day = date?.day
  const validDay = Number.isInteger(day) && day! >= 1 && day! <= 31
  const value = new Date(Date.UTC(year, month! - 1, validDay ? day : 1))
  return new Intl.DateTimeFormat('en', {
    year: 'numeric',
    month: 'long',
    day: validDay ? 'numeric' : undefined,
    timeZone: 'UTC',
  }).format(value)
}
