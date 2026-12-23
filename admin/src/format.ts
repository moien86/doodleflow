const LABELS: Record<string, string> = {
  MAX: 'Max', ULTRA: 'Ultra', ULTRA_MAX: 'Ultra Max',
  SKETCH: 'Sketch', LINE_ART: 'Line Art', PENCIL: 'Pencil', ARTISTIC: 'Artistic',
  SIMPLE: 'Simple', MEDIUM: 'Medium', DETAILED: 'Detailed', HIGH_DETAIL: 'High Detail',
  COMPLETED: 'Completed', FAILED: 'Failed', CANCELLED: 'Cancelled', NOT_ENOUGH_TOKENS: 'Not enough tokens',
  premium_monthly: '30 days', premium_yearly: '365 days',
  LOVE: 'Love', WORDS: 'Words', ANIMALS: 'Animals', CHARACTERS: 'Characters', FLOWERS: 'Flowers', NATURE: 'Nature',
}
export const label = (value: string) => LABELS[value] ?? value

export const QUALITIES = ['MAX', 'ULTRA', 'ULTRA_MAX']
export const STYLES = ['SKETCH', 'LINE_ART', 'PENCIL', 'ARTISTIC']
export const COMPLEXITIES = ['SIMPLE', 'MEDIUM', 'DETAILED', 'HIGH_DETAIL']
export const OUTCOMES = ['COMPLETED', 'FAILED', 'CANCELLED', 'NOT_ENOUGH_TOKENS']

const LOCALE = 'en'
const plain = new Intl.NumberFormat(LOCALE, { maximumFractionDigits: 0 })
const compact = new Intl.NumberFormat(LOCALE, { notation: 'compact', maximumFractionDigits: 1 })
export const number = (value: number) => plain.format(value)
export const short = (value: number) => (Math.abs(value) < 10_000 ? plain : compact).format(value)
export const percent = (part: number, whole: number) => (whole === 0 ? '–' : `${Math.round((part / whole) * 100)}%`)
export const seconds = (millis: number | null) => (millis == null ? '–' : `${(millis / 1000).toFixed(1)} s`)

export const dateTime = (at: number) => new Date(at).toLocaleString(LOCALE, { dateStyle: 'medium', timeStyle: 'short' })
/** For a calendar day like 2026-06-15, whatever the time zone. */
export const day = (date: string) => new Date(`${date}T12:00:00`).toLocaleDateString(LOCALE, { month: 'short', day: 'numeric' })

const relative = new Intl.RelativeTimeFormat(LOCALE, { numeric: 'auto' })
export function ago(at: number): string {
  const minutes = Math.round((at - Date.now()) / 60_000)
  if (minutes > -60) return relative.format(Math.min(minutes, 0), 'minute')
  if (minutes > -24 * 60) return relative.format(Math.round(minutes / 60), 'hour')
  return relative.format(Math.round(minutes / 1440), 'day')
}

const languages = new Intl.DisplayNames(LOCALE, { type: 'language' })
export function language(code: string): string {
  try {
    return languages.of(code) ?? code
  } catch {
    return code
  }
}
export const userName = (id: string) => id.slice(0, 8)
