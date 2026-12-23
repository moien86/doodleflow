import { type ReactNode, useState } from 'react'
import { Area, Bar, BarChart, CartesianGrid, ComposedChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { Day, Share } from './api'
import { Card } from './components'
import { day, label, number, percent, short } from './format'

interface Series { key: keyof Omit<Day, 'date'>; name: string; color: string }

/** One value per day: a line for a level, columns for amounts. Several series are stacked. Can be read as a table too. */
export function DailyChart({ title, data, series, line = false }: { title: string; data: Day[]; series: Series[]; line?: boolean }) {
  const [asTable, setTable] = useState(false)
  const isEmpty = data.every((row) => series.every((s) => row[s.key] === 0))
  const Chart = line ? ComposedChart : BarChart
  return (
    <Card title={title} action={<button className="plain" aria-pressed={asTable} onClick={() => setTable(!asTable)}>{asTable ? 'Chart' : 'Table'}</button>}>
      {series.length > 1 && !asTable && (
        <ul className="legend">{series.map((s) => <li key={s.key}><Key color={s.color} />{s.name}</li>)}</ul>
      )}
      {asTable ? (
        <div className="chart scroll">
          <table>
            <thead><tr><th>Day</th>{series.map((s) => <th key={s.key} className="number">{s.name}</th>)}</tr></thead>
            <tbody>{data.toReversed().map((row) => <tr key={row.date}><td>{day(row.date)}</td>{series.map((s) => <td key={s.key} className="number">{number(row[s.key])}</td>)}</tr>)}</tbody>
          </table>
        </div>
      ) : isEmpty ? (
        <p className="chart empty">Nothing in this period yet</p>
      ) : (
        <div className="chart">
          <ResponsiveContainer width="100%" height="100%">
            <Chart data={data} margin={{ top: 8, right: 8, bottom: 0, left: 0 }} accessibilityLayer>
              <CartesianGrid vertical={false} stroke="var(--line)" />
              <XAxis dataKey="date" tickFormatter={day} tickLine={false} axisLine={{ stroke: 'var(--line)' }} minTickGap={28} tick={TICK} />
              <YAxis width={44} allowDecimals={false} tickFormatter={short} tickLine={false} axisLine={false} tick={TICK} />
              <Tooltip
                isAnimationActive={false}
                cursor={line ? { stroke: 'var(--muted)' } : { fill: 'var(--hover)' }}
                content={({ active, payload }) => {
                  const row = payload?.[0]?.payload as Day | undefined
                  return active && row ? <Hint row={row} series={series} /> : null
                }}
              />
              {series.map((s, index) => line ? (
                <Area key={s.key} dataKey={s.key} name={s.name} type="linear" stroke={s.color} strokeWidth={2} fill={s.color} fillOpacity={0.1}
                  isAnimationActive={false} activeDot={{ r: 4, stroke: 'var(--card)', strokeWidth: 2 }} />
              ) : (
                <Bar key={s.key} dataKey={s.key} name={s.name} stackId="all" fill={s.color} maxBarSize={24} stroke="var(--card)" strokeWidth={series.length > 1 ? 1 : 0}
                  radius={index === series.length - 1 ? [4, 4, 0, 0] : 0} isAnimationActive={false} />
              ))}
            </Chart>
          </ResponsiveContainer>
        </div>
      )}
    </Card>
  )
}

const TICK = { fill: 'var(--muted)', fontSize: 12 }
const Key = ({ color }: { color: string }) => (
  <svg width="12" height="12" aria-hidden><rect width="12" height="12" rx="3" fill={color} /></svg>
)

function Hint({ row, series }: { row: Day; series: Series[] }) {
  return (
    <div className="hint">
      <p className="muted">{day(row.date)}</p>
      {series.map((s) => <p key={s.key}><Key color={s.color} /><b>{number(row[s.key])}</b> {s.name}</p>)}
    </div>
  )
}

/** How a whole is divided. [order] keeps an inherent order, like quality levels; otherwise the largest comes first. */
export function Shares({ title, data, order, name = label, empty = 'Nothing in this period yet' }: {
  title: string; data: Share[]; order?: string[]; name?: (value: string) => ReactNode; empty?: string
}) {
  const rows = order ? order.map((id) => ({ name: id, count: data.find((row) => row.name === id)?.count ?? 0 })) : data
  const total = rows.reduce((sum, row) => sum + row.count, 0)
  const most = Math.max(...rows.map((row) => row.count), 1)
  return (
    <Card title={title}>
      {total === 0 ? <p className="empty">{empty}</p> : (
        <ul className="shares">
          {rows.map((row) => (
            <li key={row.name} title={`${number(row.count)} · ${percent(row.count, total)}`}>
              <span className="name">{name(row.name)}</span>
              <svg aria-hidden preserveAspectRatio="none"><rect width={`${(row.count / most) * 100}%`} height="100%" rx="4" /></svg>
              <span className="number">{short(row.count)}</span>
              <span className="number muted">{percent(row.count, total)}</span>
            </li>
          ))}
        </ul>
      )}
    </Card>
  )
}
