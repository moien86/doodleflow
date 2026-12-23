import { Link } from 'react-router-dom'
import { type Generation, type Page, type QualityUse, search } from '../api'
import { Card, Loaded, Outcome, PageHeader, Pager, RangeSelect, Select, useApi, useFilters } from '../components'
import { ago, dateTime, label, number, OUTCOMES, percent, QUALITIES, seconds, STYLES, userName } from '../format'

export function Drawings() {
  const { get, set } = useFilters()
  const filter = Object.fromEntries(['source', 'quality', 'style', 'outcome', 'templateId', 'page'].map((name) => [name, get(name)]))
  const qualities = useApi<QualityUse[]>(`/qualities${search({ days: get('days') || 30 })}`)
  const query = useApi<Page<Generation>>(`/drawings${search({ ...filter, days: get('days') || 30 })}`)
  return (
    <>
      <PageHeader title="Drawings"><RangeSelect /></PageHeader>
      <Loaded query={qualities}>
        {(data) => (
          <Card title="Quality levels">
            <div className="scroll">
              <table>
                <thead><tr><th>Quality</th><th className="number">Drawings</th><th className="number">Share</th><th className="number">Average time</th><th className="number">Average strokes</th><th className="number">Failed</th><th className="number">Tokens</th></tr></thead>
                <tbody>
                  {QUALITIES.map((name) => {
                    const row = data.find((q) => q.name === name)
                    return (
                      <tr key={name}>
                        <td>{label(name)}</td>
                        <td className="number">{number(row?.count ?? 0)}</td>
                        <td className="number">{percent(row?.count ?? 0, data.reduce((sum, q) => sum + q.count, 0))}</td>
                        <td className="number">{seconds(row?.averageMillis ?? null)}</td>
                        <td className="number">{row?.averageStrokes == null ? '–' : number(row.averageStrokes)}</td>
                        <td className="number">{number(row?.failures ?? 0)}</td>
                        <td className="number">{number(row?.tokens ?? 0)}</td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
          </Card>
        )}
      </Loaded>
      <div className="section-header">
        <h2>All attempts</h2>
        <div className="filters">
          <Select name="Source" all="Photos and templates" value={get('source')} options={[['photo', 'Photos'], ['template', 'Templates']]} onChange={(v) => set('source', v)} />
          <Select name="Quality" all="All qualities" value={get('quality')} options={QUALITIES} onChange={(v) => set('quality', v)} />
          <Select name="Style" all="All styles" value={get('style')} options={STYLES} onChange={(v) => set('style', v)} />
          <Select name="Result" all="All results" value={get('outcome')} options={OUTCOMES} onChange={(v) => set('outcome', v)} />
          {get('templateId') && <button onClick={() => set('templateId', '')}>Template: {get('templateId')} ✕</button>}
        </div>
      </div>
      <Loaded query={query}>{(data) => <Card><DrawingTable items={data.items} /><Pager {...data} /></Card>}</Loaded>
    </>
  )
}

export function DrawingTable({ items, withUser = true }: { items: Generation[]; withUser?: boolean }) {
  return (
    <div className="scroll">
      <table>
        <thead><tr><th>When</th>{withUser && <th>User</th>}<th>Source</th><th>Style</th><th>Complexity</th><th>Quality</th><th>Result</th><th className="number">Strokes</th><th className="number">Time</th><th className="number">Tokens</th></tr></thead>
        <tbody>
          {items.map((item) => (
            <tr key={item.userId + item.id}>
              <td title={dateTime(item.at)}>{ago(item.at)}</td>
              {withUser && <td><Link className="mono" to={`/users/${item.userId}`}>{userName(item.userId)}</Link></td>}
              <td>{item.templateId ? (item.templateName ?? item.templateId) : 'Photo'}</td>
              <td>{label(item.style)}</td><td>{label(item.complexity)}</td><td>{item.quality ? label(item.quality) : '–'}</td>
              <td><Outcome value={item.outcome} /></td>
              <td className="number">{number(item.strokes)}</td><td className="number">{seconds(item.durationMillis)}</td><td className="number">{number(item.tokens)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
