import { useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { api, type Generation, type Page, search, type UserDetail, type UserPage } from '../api'
import { DailyChart, Shares } from '../charts'
import { Card, DeleteButton, Loaded, PageHeader, Pager, RangeSelect, Select, Tile, useApi, useFilters } from '../components'
import { ago, dateTime, language, number, QUALITIES, userName } from '../format'
import { useAccount } from '../session'
import { DrawingTable } from './Drawings'

const balance = (tokens: number | null) => (tokens === null ? 'Unlimited' : number(tokens))

export function Users() {
  const { get, set } = useFilters()
  const filter = ['search', 'activity', 'language', 'appVersion', 'sort', 'page'].map((name) => [name, get(name)])
  const query = useApi<UserPage>(`/users${search(Object.fromEntries(filter))}`)
  return (
    <>
      <PageHeader title="Users">
        <input type="search" aria-label="Search by ID" placeholder="Search by ID" value={get('search')} maxLength={64} onChange={(e) => set('search', e.target.value.trim())} />
        <Select name="Activity" all="Any activity" value={get('activity')} options={[['active', 'Active in the last 7 days'], ['inactive', 'Away for 30 days']]} onChange={(v) => set('activity', v)} />
        <Select name="Language" all="All languages" value={get('language')} options={(query.data?.languages ?? []).map((l) => [l, language(l)])} onChange={(v) => set('language', v)} />
        <Select name="App version" all="All versions" value={get('appVersion')} options={query.data?.appVersions ?? []} onChange={(v) => set('appVersion', v)} />
        <Select name="Sort by" value={get('sort') || 'lastSeen'} options={[['lastSeen', 'Last seen first'], ['firstSeen', 'Newest first'], ['drawings', 'Most drawings first'], ['tokens', 'Most tokens first']]} onChange={(v) => set('sort', v === 'lastSeen' ? '' : v)} />
      </PageHeader>
      <Loaded query={query}>
        {(data) => (
          <Card>
            <div className="scroll">
              <table>
                <thead><tr><th>User</th><th>Last seen</th><th>First seen</th><th>Language</th><th>App</th><th>Android</th><th className="number">Drawings</th><th className="number">Tokens used</th><th className="number">Balance</th></tr></thead>
                <tbody>
                  {data.items.map((user) => (
                    <tr key={user.id}>
                      <td><Link className="mono" to={`/users/${user.id}`}>{userName(user.id)}</Link></td>
                      <td title={dateTime(user.lastSeenAt)}>{ago(user.lastSeenAt)}</td>
                      <td title={dateTime(user.firstSeenAt)}>{ago(user.firstSeenAt)}</td>
                      <td>{language(user.language)}</td><td>{user.appVersion}</td><td>{user.androidVersion}</td>
                      <td className="number">{number(user.drawings)}</td><td className="number">{number(user.tokens)}</td><td className="number">{balance(user.tokenBalance)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pager {...data} />
          </Card>
        )}
      </Loaded>
    </>
  )
}

export function User() {
  const { id = '' } = useParams()
  const { get } = useFilters()
  const { canEdit } = useAccount()
  const navigate = useNavigate()
  const client = useQueryClient()
  const query = useApi<UserDetail>(`/users/${encodeURIComponent(id)}${search({ days: get('days') || 30 })}`)
  const drawings = useApi<Page<Generation>>(`/drawings${search({ userId: id, page: get('page') })}`)
  const remove = async () => {
    await api(`/users/${encodeURIComponent(id)}`, { method: 'DELETE' })
    client.clear()
    navigate('/users')
  }
  return (
    <>
      <PageHeader title={<><Link to="/users">Users</Link> / <span className="mono">{userName(id)}</span></>}><RangeSelect /></PageHeader>
      <Loaded query={query}>
        {(user) => (
          <>
            <div className="tiles">
              <Tile title="Drawings" value={user.drawings} note="Since the first day" />
              <Tile title="Tokens used" value={user.tokens} note={`Balance: ${balance(user.tokenBalance)}`} />
              <Tile title="Drawn on a canvas" value={user.canvasRuns} note="Since the first day" />
              <Tile title="App opened" value={user.opens} note={`Last ${ago(user.lastSeenAt)}`} />
            </div>
            <div className="grid two">
              <DailyChart title="Drawings per day" data={user.daily} series={[
                { key: 'photos', name: 'From photos', color: 'var(--series-1)' },
                { key: 'templates', name: 'From templates', color: 'var(--series-2)' },
              ]} />
              <DailyChart title="Tokens used per day" data={user.daily} series={[{ key: 'tokens', name: 'Tokens', color: 'var(--series-1)' }]} />
              <Shares title="Quality of photo drawings" data={user.qualities} order={QUALITIES} empty="No photo drawings yet" />
              <Card title="Installation">
                <dl>
                  <dt>ID</dt><dd className="mono">{user.id}</dd>
                  <dt>First seen</dt><dd>{dateTime(user.firstSeenAt)}</dd>
                  <dt>Last seen</dt><dd>{dateTime(user.lastSeenAt)}</dd>
                  <dt>App version</dt><dd>{user.appVersion}</dd>
                  <dt>Android version</dt><dd>{user.androidVersion}</dd>
                  <dt>Language</dt><dd>{language(user.language)}</dd>
                </dl>
                {canEdit && (
                  <DeleteButton question="This removes the installation and all of its statistics. If the app is still used with sharing turned on, it appears again as a new user." onConfirm={remove}>
                    Delete statistics
                  </DeleteButton>
                )}
              </Card>
            </div>
            <Card title="Drawings">
              {drawings.data && <><DrawingTable items={drawings.data.items} withUser={false} /><Pager {...drawings.data} /></>}
              {drawings.error && <p role="alert">{drawings.error.message}</p>}
            </Card>
          </>
        )}
      </Loaded>
    </>
  )
}
