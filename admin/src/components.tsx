import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { type ReactNode, useEffect, useMemo, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { api } from './api'
import { label, number, short } from './format'
import { INKS, parseStrokes, SCALE } from './strokes'

export const useApi = <T,>(path: string) =>
  useQuery({ queryKey: [path], queryFn: () => api<T>(path), placeholderData: keepPreviousData })

/** Filters live in the address, so a view can be bookmarked and the back button works. */
export function useFilters() {
  const [params, setParams] = useSearchParams()
  const get = (name: string) => params.get(name) ?? ''
  const set = (name: string, value: string) =>
    setParams((old) => {
      const next = new URLSearchParams(old)
      if (value) next.set(name, value)
      else next.delete(name)
      if (name !== 'page') next.delete('page')
      return next
    }, { replace: name !== 'page' })
  return { get, set }
}

export function PageHeader({ title, children }: { title: ReactNode; children?: ReactNode }) {
  return (
    <header className="page-header">
      <h1>{title}</h1>
      <div className="filters">{children}</div>
    </header>
  )
}

export function Card({ title, action, children, className = '' }: { title?: string; action?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={`card ${className}`}>
      {title && <div className="card-title"><h2>{title}</h2>{action}</div>}
      {children}
    </section>
  )
}

/** Shows [children] with the data; keeps the old data dimmed while newer data is on its way. */
export function Loaded<T>({ query, children }: { query: ReturnType<typeof useApi<T>>; children: (data: T) => ReactNode }) {
  if (query.data) {
    return (
      <div className="stack" aria-busy={query.isPlaceholderData}>
        {query.error && <p className="notice bad" role="alert">These numbers may be old: {query.error.message}</p>}
        {children(query.data)}
      </div>
    )
  }
  if (query.error) {
    return (
      <Card>
        <p className="empty" role="alert">{query.error.message} <button onClick={() => query.refetch()}>Try again</button></p>
      </Card>
    )
  }
  return <p className="empty" role="status">Loading…</p>
}

export function Select({ name, value, options, onChange, all }: {
  name: string; value: string; options: (string | [string, string])[]; onChange: (value: string) => void; all?: string
}) {
  return (
    <select aria-label={name} value={value} onChange={(event) => onChange(event.target.value)}>
      {all && <option value="">{all}</option>}
      {options.map((option) => {
        const [id, text] = Array.isArray(option) ? option : [option, label(option)]
        return <option key={id} value={id}>{text}</option>
      })}
    </select>
  )
}

export function RangeSelect() {
  const { get, set } = useFilters()
  const days = [['7', 'Last 7 days'], ['30', 'Last 30 days'], ['90', 'Last 90 days'], ['365', 'Last year']] as [string, string][]
  return <Select name="Period" value={get('days') || '30'} options={days} onChange={(value) => set('days', value === '30' ? '' : value)} />
}

export function Tile({ title, value, previous, note, goodWhenUp = true }: {
  title: string; value: number | string; previous?: number; note?: string; goodWhenUp?: boolean
}) {
  let change: ReactNode = note
  if (typeof value === 'number' && previous !== undefined) {
    if (previous === 0) change = value === 0 ? 'No change' : 'None in the period before'
    else {
      const difference = Math.round(((value - previous) / previous) * 100)
      const isGood = difference === 0 ? undefined : difference > 0 === goodWhenUp
      change = (
        <><b className={isGood === undefined ? '' : isGood ? 'good' : 'bad'}>{difference > 0 ? '▲ +' : difference < 0 ? '▼ ' : ''}{difference}%</b> vs. period before</>
      )
    }
  }
  return (
    <section className="card tile">
      <h2>{title}</h2>
      <p className="value" title={typeof value === 'number' ? number(value) : undefined}>{typeof value === 'number' ? short(value) : value}</p>
      <p className="muted">{change ?? '\u00a0'}</p>
    </section>
  )
}

export function Pager({ total, pageSize }: { total: number; pageSize: number }) {
  const { get, set } = useFilters()
  const page = Number(get('page') || 0)
  const last = Math.max(0, Math.ceil(total / pageSize) - 1)
  return (
    <nav className="pager" aria-label="Pages">
      <span className="muted">{total === 0 ? 'Nothing found' : `${number(page * pageSize + 1)}–${number(Math.min(total, (page + 1) * pageSize))} of ${number(total)}`}</span>
      <button disabled={page <= 0} onClick={() => set('page', page === 1 ? '' : String(page - 1))}>Previous</button>
      <button disabled={page >= last} onClick={() => set('page', String(page + 1))}>Next</button>
    </nav>
  )
}

export function Outcome({ value }: { value: string }) {
  const [tone, icon] = { COMPLETED: ['good', '✓'], FAILED: ['bad', '!'] }[value] ?? ['', '–']
  return <span className={`badge ${tone}`}><span aria-hidden>{icon}</span> {label(value)}</span>
}

export function Drawing({ strokes, aspectRatio, title }: { strokes: string; aspectRatio: number; title: string }) {
  const width = aspectRatio >= 1 ? SCALE : SCALE * aspectRatio
  const height = width / aspectRatio
  const paths = useMemo(
    () => parseStrokes(strokes).map((stroke) => ({
      ...stroke,
      d: `M${stroke.points.map(([x, y]) => `${((x / SCALE) * width).toFixed(1)} ${((y / SCALE) * height).toFixed(1)}`).join('L')}`,
    })),
    [strokes, width, height],
  )
  return (
    <svg className="drawing" role="img" aria-label={title} viewBox={`-60 -60 ${width + 120} ${height + 120}`}>
      {paths.map((path, index) => <path key={index} d={path.d} stroke={INKS[path.color]} strokeWidth={SCALE * (0.0035 + 0.0019 * path.brush)} />)}
    </svg>
  )
}

export function Dialog({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => ref.current?.showModal(), [])
  return (
    <dialog ref={ref} aria-label={title} onCancel={onClose}>
      <div className="card-title"><h2>{title}</h2><button className="plain" aria-label="Close" onClick={onClose}>✕</button></div>
      {children}
    </dialog>
  )
}

/** A button that asks before it does something that cannot be undone. */
export function DeleteButton({ children, question, onConfirm }: { children: string; question: string; onConfirm: () => Promise<unknown> }) {
  const [isAsking, setAsking] = useState(false)
  const [error, setError] = useState('')
  const [isBusy, setBusy] = useState(false)
  const confirm = async () => {
    setBusy(true)
    try {
      await onConfirm()
      setAsking(false)
    } catch (problem) {
      setError((problem as Error).message)
    }
    setBusy(false)
  }
  return (
    <>
      <button type="button" className="danger" onClick={() => setAsking(true)}>{children}</button>
      {isAsking && (
        <Dialog title={children} onClose={() => setAsking(false)}>
          <p>{question}</p>
          {error && <p className="notice bad" role="alert">{error}</p>}
          <div className="actions">
            <button type="button" onClick={() => setAsking(false)}>Cancel</button>
            <button type="button" className="danger solid" disabled={isBusy} onClick={confirm}>Delete</button>
          </div>
        </Dialog>
      )}
    </>
  )
}
