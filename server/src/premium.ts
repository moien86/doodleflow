import { createPublicKey, type KeyObject, verify } from 'node:crypto'
import { type Database } from './database.js'
import { PAGE_SIZE, type Range, startOf } from './statistics.js'

const DAY = 24 * 60 * 60 * 1000

/** The same list as `PremiumPlan` in the app. */
export const PLANS: Record<string, { days: number }> = {
  premium_monthly: { days: 30 },
  premium_yearly: { days: 365 },
}

export interface StoreSettings {
  /** From Myket's developer panel. Without it the server cannot check anything. */
  publicKey: KeyObject
  packageName: string
  /** Optional. Lets the server ask Myket whether a payment was taken back. */
  accessToken?: string
  /** What a plan costs in Toman, for the income in the dashboard. */
  prices: Record<string, number>
}

export const purchaseSchema = {
  type: 'object',
  required: ['receipt', 'signature'],
  additionalProperties: false,
  properties: { receipt: { type: 'string', maxLength: 4000 }, signature: { type: 'string', maxLength: 1000 } },
} as const

interface Receipt {
  productId: string
  packageName: string
  purchaseTime: number
  purchaseState?: number
  purchaseToken?: string
  token?: string
}

export function readPublicKey(base64: string): KeyObject {
  try {
    return createPublicKey({ key: Buffer.from(base64.replace(/\s/g, ''), 'base64'), format: 'der', type: 'spki' })
  } catch {
    throw new Error('MYKET_PUBLIC_KEY is not a public key. Copy it again from the developer panel of Myket.')
  }
}

/** Purchases of Premium. They hold no name, account or phone: only what was bought and when. */
export class Premium {
  constructor(
    private readonly db: Database,
    private readonly store: StoreSettings | undefined,
    private readonly now: () => number = Date.now,
    private readonly request: typeof fetch = fetch,
  ) {}

  get isConfigured(): boolean {
    return this.store !== undefined
  }

  /** Whether the plan of this receipt runs now. Remembers every genuine one. */
  async check(receipt: string, signature: string): Promise<boolean> {
    const store = this.store!
    // Myket signs with SHA-1; that is part of its protocol.
    if (!verify('RSA-SHA1', Buffer.from(receipt), store.publicKey, Buffer.from(signature, 'base64'))) return false
    const purchase = JSON.parse(receipt) as Receipt
    const plan = Object.hasOwn(PLANS, purchase.productId) ? PLANS[purchase.productId] : undefined
    const token = purchase.purchaseToken || purchase.token
    if (!plan || !token || purchase.packageName !== store.packageName || !Number.isSafeInteger(purchase.purchaseTime)) return false
    if ((purchase.purchaseState ?? 0) !== 0) return false

    const now = this.now()
    const endsAt = purchase.purchaseTime + plan.days * DAY
    this.db
      .prepare(
        `INSERT INTO purchases (token, product_id, purchased_at, ends_at, price, first_seen_at, last_seen_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?6)
         ON CONFLICT (token) DO UPDATE SET last_seen_at = excluded.last_seen_at`,
      )
      .run(token, purchase.productId, purchase.purchaseTime, endsAt, store.prices[purchase.productId] ?? null, now)
    if (endsAt <= now) return false
    return !(await this.isTakenBack(token, purchase.productId))
  }

  /** Asks Myket at most once a day per purchase. While Myket cannot be reached, the last answer counts. */
  private async isTakenBack(token: string, productId: string): Promise<boolean> {
    const known = this.db.prepare('SELECT is_refunded, checked_at FROM purchases WHERE token = ?').get(token) as {
      is_refunded: number
      checked_at: number | null
    }
    const { accessToken, packageName } = this.store!
    if (!accessToken || (known.checked_at && this.now() - known.checked_at < DAY)) return known.is_refunded === 1
    try {
      const path = [packageName, 'purchases', 'products', productId, 'tokens', token].map(encodeURIComponent).join('/')
      const response = await this.request(`https://developer.myket.ir/api/applications/${path}`, {
        headers: { 'X-Access-Token': accessToken },
        signal: AbortSignal.timeout(5000),
      })
      if (!response.ok) throw new Error(`HTTP ${response.status}`)
      const { purchaseState } = (await response.json()) as { purchaseState?: number }
      if (purchaseState !== 0 && purchaseState !== 1) throw new Error('an answer without purchaseState')
      this.db.prepare('UPDATE purchases SET is_refunded = ?, checked_at = ? WHERE token = ?').run(purchaseState, this.now(), token)
      return purchaseState === 1
    } catch (error) {
      console.warn(`Myket could not confirm a purchase: ${(error as Error).message}`)
      return known.is_refunded === 1
    }
  }

  overview(range: Range & { page: number }) {
    const from = startOf(range, this.now())
    const totals = (start: number, end: number) =>
      this.db
        .prepare(
          `SELECT count(*) AS sales, coalesce(sum(price), 0) AS income FROM purchases
           WHERE is_refunded = 0 AND purchased_at >= ? AND purchased_at < ?`,
        )
        .get(start, end)
    const one = (sql: string, ...values: number[]) => (this.db.prepare(sql).get(...values) as { n: number }).n
    return {
      isConfigured: this.isConfigured,
      active: one('SELECT count(*) AS n FROM purchases WHERE is_refunded = 0 AND ends_at > ?', this.now()),
      withoutPrice: one('SELECT count(*) AS n FROM purchases WHERE price IS NULL'),
      current: totals(from, this.now() + 1),
      previous: totals(from - range.days * DAY, from),
      total: one('SELECT count(*) AS n FROM purchases'),
      pageSize: PAGE_SIZE,
      items: this.db
        .prepare(
          `SELECT substr(token, 1, 8) AS id, product_id AS productId, purchased_at AS purchasedAt, ends_at AS endsAt, price,
                  last_seen_at AS lastSeenAt, is_refunded AS isRefunded
           FROM purchases ORDER BY purchased_at DESC, token LIMIT ${PAGE_SIZE} OFFSET ?`,
        )
        .all(range.page * PAGE_SIZE)
        .map((row) => ({ ...row, isRefunded: row.isRefunded === 1 })),
    }
  }
}
