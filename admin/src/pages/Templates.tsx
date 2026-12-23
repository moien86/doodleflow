import { useQueryClient } from '@tanstack/react-query'
import { type FormEvent, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, search, type Template, type TemplateContent } from '../api'
import { Card, DeleteButton, Dialog, Drawing, Loaded, PageHeader, RangeSelect, Select, useApi, useFilters } from '../components'
import { COMPLEXITIES, label, number } from '../format'
import { useAccount } from '../session'
import { formatStrokes, strokesFromSvg } from '../strokes'

/** The app shows this many on its home screen. */
const FEATURED = 6

export function Templates() {
  const { get, set } = useFilters()
  const { canEdit } = useAccount()
  const [editing, setEditing] = useState<Template | 'new'>()
  const query = useApi<{ templates: Template[]; categories: string[] }>(`/templates${search({ days: get('days') || 30 })}`)
  return (
    <>
      <PageHeader title="Templates">
        <RangeSelect />
        {canEdit && <button className="primary" onClick={() => setEditing('new')}>Add template</button>}
      </PageHeader>
      <Loaded query={query}>
        {({ templates, categories }) => {
          const featured = new Set(templates.filter((t) => t.isPublished).slice(0, FEATURED).map((t) => t.id))
          const text = get('search').toLowerCase()
          const shown = templates.filter(
            (t) =>
              (t.name.toLowerCase().includes(text) || t.id.includes(text)) &&
              (!get('category') || t.category === get('category')) &&
              (!get('state') || t.isPublished === (get('state') === 'published')),
          )
          if (get('sort') === 'recent') shown.sort((a, b) => b.recentDrawings - a.recentDrawings)
          if (get('sort') === 'total') shown.sort((a, b) => b.drawings - a.drawings)
          return (
            <>
              <Card title="Categories">
                <div className="scroll">
                  <table>
                    <thead><tr><th>Category</th><th className="number">Published</th><th className="number">Hidden</th><th className="number">Drawings in this period</th><th className="number">Drawings in total</th><th>Most popular</th></tr></thead>
                    <tbody>
                      {categories.map((category) => {
                        const own = templates.filter((t) => t.category === category)
                        const best = own.reduce<Template | undefined>((top, t) => (t.recentDrawings > (top?.recentDrawings ?? 0) ? t : top), undefined)
                        const sum = (key: 'drawings' | 'recentDrawings') => own.reduce((total, t) => total + t[key], 0)
                        return (
                          <tr key={category}>
                            <td><button className="link" onClick={() => set('category', category)}>{label(category)}</button></td>
                            <td className="number">{own.filter((t) => t.isPublished).length}</td><td className="number">{own.filter((t) => !t.isPublished).length}</td>
                            <td className="number">{number(sum('recentDrawings'))}</td><td className="number">{number(sum('drawings'))}</td><td>{best?.name ?? '–'}</td>
                          </tr>
                        )
                      })}
                    </tbody>
                  </table>
                </div>
              </Card>
              <div className="section-header">
                <h2>{shown.length === templates.length ? `All ${templates.length} templates` : `${shown.length} of ${templates.length} templates`}</h2>
                <div className="filters">
                  <input type="search" aria-label="Search templates" placeholder="Search templates" value={get('search')} onChange={(e) => set('search', e.target.value)} />
                  <Select name="Category" all="All categories" value={get('category')} options={categories} onChange={(v) => set('category', v)} />
                  <Select name="State" all="Published and hidden" value={get('state')} options={[['published', 'Published'], ['hidden', 'Hidden']]} onChange={(v) => set('state', v)} />
                  <Select name="Sort by" value={get('sort')} options={[['', 'As in the app'], ['recent', 'Popular in this period'], ['total', 'Popular in total']]} onChange={(v) => set('sort', v)} />
                </div>
              </div>
              {shown.length === 0 && <p className="empty">No template matches these filters.</p>}
              <ul className="gallery">
                {shown.map((t) => (
                  <li key={t.id} className={t.isPublished ? 'card' : 'card hidden-template'}>
                    <button className="plain" onClick={() => setEditing(t)} aria-label={`${canEdit ? 'Edit' : 'Show'} ${t.name}`}>
                      <Drawing strokes={t.strokes} aspectRatio={t.aspectRatio} title={t.name} />
                    </button>
                    <h3>{t.name}</h3>
                    <p className="muted">{label(t.category)} · {label(t.complexity)}</p>
                    <p><b>{number(t.recentDrawings)}</b> <span className="muted">in this period · {number(t.drawings)} in total</span></p>
                    <p className="badges">
                      {!t.isPublished && <span className="badge">Hidden</span>}
                      {featured.has(t.id) && <span className="badge">On the home screen</span>}
                      {t.isPremium && <span className="badge">Premium label</span>}
                    </p>
                  </li>
                ))}
              </ul>
            </>
          )
        }}
      </Loaded>
      {editing && (
        <Editor key={editing === 'new' ? 'new' : editing.id} template={editing === 'new' ? undefined : editing} categories={query.data?.categories ?? []} onClose={() => setEditing(undefined)} />
      )}
    </>
  )
}

function Editor({ template, categories, onClose }: { template?: Template; categories: string[]; onClose: () => void }) {
  const { canEdit } = useAccount()
  const client = useQueryClient()
  const [content, setContent] = useState<TemplateContent>(() => {
    if (!template) return { name: '', category: 'LOVE', complexity: 'MEDIUM', isPremium: false, aspectRatio: 1, strokes: '', isPublished: true }
    const { name, category, complexity, isPremium, aspectRatio, strokes, isPublished } = template
    return { name, category, complexity, isPremium, aspectRatio, strokes, isPublished }
  })
  const [error, setError] = useState('')
  const [isBusy, setBusy] = useState(false)
  const change = (part: Partial<TemplateContent>) => setContent((old) => ({ ...old, ...part }))
  const url = template && `/templates/${encodeURIComponent(template.id)}`

  const act = async (work: () => Promise<unknown>) => {
    setBusy(true)
    setError('')
    try {
      await work()
      await client.invalidateQueries()
      onClose()
    } catch (problem) {
      setError((problem as Error).message)
      setBusy(false)
    }
  }
  const save = (event: FormEvent) => {
    event.preventDefault()
    if (!content.strokes) return setError('Choose an SVG file with the drawing first.')
    return act(() => api(url ?? '/templates', { method: url ? 'PUT' : 'POST', body: content }))
  }
  const load = async (file?: File) => {
    if (!file) return
    setError('')
    try {
      if (file.size > 5_000_000) throw new Error('This file is too large. The limit is 5 MB.')
      const { strokes, aspectRatio } = strokesFromSvg(await file.text())
      change({ strokes: formatStrokes(strokes), aspectRatio, name: content.name || file.name.replace(/\.svg$/i, '').slice(0, 40) })
    } catch (problem) {
      setError((problem as Error).message)
    }
  }

  return (
    <Dialog title={template ? template.name : 'Add template'} onClose={onClose}>
      <form onSubmit={save} className="editor">
        <div>
          <div className="paper">{content.strokes ? <Drawing {...content} title="Preview" /> : <p>The drawing appears here</p>}</div>
          {content.strokes && <p className="muted">{number(content.strokes.split('\n').length)} strokes</p>}
          {canEdit && (
            <label className="field">{template ? 'Replace the drawing (SVG)' : 'Drawing (SVG)'}
              <input type="file" accept=".svg,image/svg+xml" onChange={(e) => load(e.target.files?.[0])} />
            </label>
          )}
        </div>
        <fieldset disabled={!canEdit}>
          <label className="field">Name<input required maxLength={40} value={content.name} onChange={(e) => change({ name: e.target.value })} /></label>
          <label className="field">Category<Select name="Template category" value={content.category} options={categories} onChange={(category) => change({ category })} /></label>
          <label className="field">Complexity (sets the price)<Select name="Template complexity" value={content.complexity} options={COMPLEXITIES} onChange={(complexity) => change({ complexity })} /></label>
          <label className="check"><input type="checkbox" checked={content.isPublished} onChange={(e) => change({ isPublished: e.target.checked })} />Published in the app</label>
          <label className="check"><input type="checkbox" checked={content.isPremium} onChange={(e) => change({ isPremium: e.target.checked })} />Show the Premium label</label>
          {template && (
            <p className="muted">{number(template.drawings)} drawings by {number(template.users)} users. <Link to={`/drawings?days=365&templateId=${encodeURIComponent(template.id)}`}>Show them</Link></p>
          )}
        </fieldset>
        {error && <p className="notice bad" role="alert">{error}</p>}
        <div className="actions">
          {url && canEdit && (
            <>
              <DeleteButton question="Finished drawings and statistics stay. To take it out of the app only for now, turn off “Published in the app” instead." onConfirm={() => act(() => api(url, { method: 'DELETE' }))}>
                Delete template
              </DeleteButton>
              <button type="button" disabled={isBusy} onClick={() => act(() => api(`${url}/top`, { method: 'POST' }))}>Move to the top</button>
            </>
          )}
          <span className="grow" />
          <button type="button" onClick={onClose}>{canEdit ? 'Cancel' : 'Close'}</button>
          {canEdit && <button className="primary" disabled={isBusy}>{template ? 'Save' : 'Add'}</button>}
        </div>
      </form>
    </Dialog>
  )
}
