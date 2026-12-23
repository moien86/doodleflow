import { Link } from 'react-router-dom'
import { type Overview as Data, search } from '../api'
import { DailyChart, Shares } from '../charts'
import { Loaded, PageHeader, RangeSelect, Tile, useApi, useFilters } from '../components'
import { COMPLEXITIES, language, number, percent, QUALITIES, STYLES } from '../format'

export function Overview() {
  const { get } = useFilters()
  const query = useApi<Data>(`/overview${search({ days: get('days') || 30 })}`)
  return (
    <>
      <PageHeader title="Overview"><RangeSelect /></PageHeader>
      <Loaded query={query}>
        {({ current, previous, ...data }) => (
          <>
            <div className="tiles">
              <Tile title="Active users" value={current.activeUsers} previous={previous.activeUsers} />
              <Tile title="New users" value={current.newUsers} previous={previous.newUsers} />
              <Tile title="Drawings" value={current.drawings} previous={previous.drawings} />
              <Tile title="Tokens used" value={current.tokens} previous={previous.tokens} />
              <Tile title="Drawn on a canvas" value={current.canvasRuns} previous={previous.canvasRuns} />
              <Tile title="Failed drawings" value={percent(current.failures, current.failures + current.drawings)} note={`${number(current.failures)} of ${number(current.failures + current.drawings)}`} />
            </div>
            <div className="grid two">
              <DailyChart title="Drawings per day" data={data.daily} series={[
                { key: 'photos', name: 'From photos', color: 'var(--series-1)' },
                { key: 'templates', name: 'From templates', color: 'var(--series-2)' },
              ]} />
              <DailyChart title="Active users per day" line data={data.daily} series={[{ key: 'activeUsers', name: 'Active users', color: 'var(--series-1)' }]} />
              <DailyChart title="Tokens used per day" data={data.daily} series={[{ key: 'tokens', name: 'Tokens', color: 'var(--series-1)' }]} />
              <DailyChart title="New users per day" data={data.daily} series={[{ key: 'newUsers', name: 'New users', color: 'var(--series-1)' }]} />
            </div>
            <div className="grid three">
              <Shares title="Quality of photo drawings" data={data.qualities} order={QUALITIES} />
              <Shares title="Styles" data={data.styles} order={STYLES} />
              <Shares title="Complexity" data={data.complexities} order={COMPLEXITIES} />
              <Shares title="Popular templates" data={data.templates.map((t) => ({ ...t, name: t.id }))}
                name={(id) => <Link to={`/drawings?templateId=${encodeURIComponent(id)}&days=${get('days') || 30}`}>{data.templates.find((t) => t.id === id)?.name}</Link>} />
              <Shares title="Attempts" data={data.outcomes} />
              <Shares title="Languages of active users" data={data.languages} name={language} />
              <Shares title="App versions of active users" data={data.versions} />
            </div>
            <p className="muted">{number(data.totalUsers)} installations share their statistics in total. People who said no are not counted anywhere.</p>
          </>
        )}
      </Loaded>
    </>
  )
}
