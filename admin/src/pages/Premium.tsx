import { type PremiumOverview, search } from '../api'
import { Card, Loaded, PageHeader, Pager, RangeSelect, Tile, useApi, useFilters } from '../components'
import { ago, dateTime, label, number } from '../format'

const toman = (price: number | null) => (price === null ? '–' : `${number(price)} T`)

export function Premium() {
  const { get } = useFilters()
  const query = useApi<PremiumOverview>(`/premium${search({ days: get('days') || 30, page: get('page') })}`)
  return (
    <>
      <PageHeader title="Premium"><RangeSelect /></PageHeader>
      <Loaded query={query}>
        {(data) => (
          <>
            {!data.isConfigured && (
              <p className="notice">Purchases are not checked yet. Set <code>MYKET_PUBLIC_KEY</code> on the server; docs/SELLING.md explains how.</p>
            )}
            <div className="tiles">
              <Tile title="Active now" value={data.active} note="Plans that have not ended" />
              <Tile title="Sales" value={data.current.sales} previous={data.previous.sales} />
              <Tile title="Income in Toman" value={data.current.income} previous={data.previous.income} />
            </div>
            <Card title="Purchases">
              <div className="scroll">
                <table>
                  <thead><tr><th>Purchase</th><th>Plan</th><th>Bought</th><th>Ends</th><th>Status</th><th>Last seen</th><th className="number">Price</th></tr></thead>
                  <tbody>
                    {data.items.map((item) => (
                      <tr key={`${item.id}-${item.purchasedAt}`}>
                        <td className="mono">{item.id}</td>
                        <td>{label(item.productId)}</td>
                        <td>{dateTime(item.purchasedAt)}</td>
                        <td>{dateTime(item.endsAt)}</td>
                        <td><Status item={item} /></td>
                        <td title={dateTime(item.lastSeenAt)}>{ago(item.lastSeenAt)}</td>
                        <td className="number">{toman(item.price)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pager {...data} />
            </Card>
            <p className="muted">
              Income is the price before Myket's share, without refunds.
              {data.withoutPrice > 0 && ` ${number(data.withoutPrice)} purchases have no price, because none was set on the server at that time.`}
              {' '}What Myket pays you is shown in its developer panel.
            </p>
          </>
        )}
      </Loaded>
    </>
  )
}

function Status({ item }: { item: PremiumOverview['items'][number] }) {
  if (item.isRefunded) return <span className="badge bad"><span aria-hidden>!</span> Refunded</span>
  if (item.endsAt > Date.now()) return <span className="badge good"><span aria-hidden>✓</span> Active</span>
  return <span className="badge"><span aria-hidden>–</span> Ended</span>
}
