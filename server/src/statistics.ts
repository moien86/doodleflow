import type { Database } from './database.js'

const DAY = 24 * 60 * 60 * 1000

/** A number of whole days up to and including today, in the time zone of the person looking. */
export interface Range {
  days: number
  /** Minutes east of UTC. */
  offset: number
}

export interface UserFilter {
  search?: string
  activity?: 'active' | 'inactive'
  language?: string
  appVersion?: string
  sort: 'lastSeen' | 'firstSeen' | 'drawings' | 'tokens'
  page: number
}

export interface DrawingFilter {
  source?: 'photo' | 'template'
  quality?: string
  style?: string
  outcome?: string
  templateId?: string
  userId?: string
  /** Without it, everything since the first day. */
  days?: number
  offset: number
  page: number
}

export const PAGE_SIZE = 25
type Row = Record<string, string | number | null>

/** Midnight at the beginning of the first day. */
export function startOf({ days, offset }: Range, now: number): number {
  const localMidnight = Math.floor((now + offset * 60_000) / DAY) * DAY - offset * 60_000
  return localMidnight - (days - 1) * DAY
}

/** Everything the dashboard shows, computed from the reported events on every request. */
export class Statistics {
  constructor(
    private readonly db: Database,
    private readonly now: () => number = Date.now,
  ) {}

  private all = (sql: string, ...values: (string | number)[]) => this.db.prepare(sql).all(...values) as Row[]
  private one = (sql: string, ...values: (string | number)[]) => this.db.prepare(sql).get(...values) as Row

  private start = (range: Range) => startOf(range, this.now())

  overview(range: Range) {
    const from = this.start(range)
    return {
      current: this.totals(from, this.now() + 1),
      previous: this.totals(from - range.days * DAY, from),
      totalUsers: this.one('SELECT count(*) AS n FROM installations').n,
      daily: this.daily(range),
      qualities: this.shares('quality', from),
      styles: this.shares('style', from),
      complexities: this.shares('complexity', from),
      outcomes: this.all(
        "SELECT outcome AS name, count(*) AS count FROM events WHERE type = 'generation' AND at >= ? GROUP BY 1 ORDER BY 2 DESC",
        from,
      ),
      templates: this.popularTemplates(from, 8),
      versions: this.all('SELECT app_version AS name, count(*) AS count FROM installations WHERE last_seen_at >= ? GROUP BY 1 ORDER BY 2 DESC LIMIT 8', from),
      languages: this.all('SELECT language AS name, count(*) AS count FROM installations WHERE last_seen_at >= ? GROUP BY 1 ORDER BY 2 DESC LIMIT 8', from),
    }
  }

  private totals(from: number, to: number) {
    return {
      ...this.one(
        `SELECT count(DISTINCT installation_id) AS activeUsers,
                count(*) FILTER (WHERE outcome = 'COMPLETED') AS drawings,
                count(*) FILTER (WHERE outcome = 'FAILED') AS failures,
                count(*) FILTER (WHERE type = 'canvas') AS canvasRuns,
                coalesce(sum(tokens), 0) AS tokens
         FROM events WHERE at >= ? AND at < ?`,
        from,
        to,
      ),
      newUsers: this.one('SELECT count(*) AS n FROM installations WHERE first_seen_at >= ? AND first_seen_at < ?', from, to).n,
    }
  }

  /** One row per day, also for days on which nothing happened. */
  private daily(range: Range, userId?: string) {
    const from = this.start(range)
    const shift = range.offset * 60_000
    const day = (column: string) => `(${column} + ${shift}) / ${DAY}`
    const events = this.all(
      `SELECT ${day('at')} AS day,
              count(DISTINCT installation_id) AS activeUsers,
              count(*) FILTER (WHERE outcome = 'COMPLETED' AND template_id IS NULL) AS photos,
              count(*) FILTER (WHERE outcome = 'COMPLETED' AND template_id IS NOT NULL) AS templates,
              coalesce(sum(tokens), 0) AS tokens
       FROM events WHERE at >= ? ${userId ? 'AND installation_id = ?' : ''} GROUP BY 1`,
      from,
      ...(userId ? [userId] : []),
    )
    const joined = this.all(
      `SELECT ${day('first_seen_at')} AS day, count(*) AS n
       FROM installations WHERE first_seen_at >= ? ${userId ? 'AND id = ?' : ''} GROUP BY 1`,
      from,
      ...(userId ? [userId] : []),
    )
    const byDay = new Map(events.map((row) => [row.day, row]))
    const newByDay = new Map(joined.map((row) => [row.day, row.n]))
    const first = Math.floor((from + shift) / DAY)
    return Array.from({ length: range.days }, (_, index) => {
      const row = byDay.get(first + index)
      return {
        date: new Date((first + index) * DAY).toISOString().slice(0, 10),
        activeUsers: row?.activeUsers ?? 0,
        photos: row?.photos ?? 0,
        templates: row?.templates ?? 0,
        tokens: row?.tokens ?? 0,
        newUsers: newByDay.get(first + index) ?? 0,
      }
    })
  }

  private shares(column: 'quality' | 'style' | 'complexity', from: number) {
    return this.all(
      `SELECT ${column} AS name, count(*) AS count FROM events
       WHERE outcome = 'COMPLETED' AND ${column} IS NOT NULL AND at >= ? GROUP BY 1 ORDER BY 2 DESC`,
      from,
    )
  }

  private popularTemplates(from: number, limit: number) {
    return this.all(
      `SELECT template_id AS id, coalesce(templates.name, template_id) AS name, count(*) AS count
       FROM events LEFT JOIN templates ON templates.id = template_id
       WHERE outcome = 'COMPLETED' AND template_id IS NOT NULL AND at >= ? GROUP BY 1 ORDER BY 3 DESC, 2 LIMIT ?`,
      from,
      limit,
    )
  }

  users(filter: UserFilter) {
    const where: string[] = ['1']
    const values: (string | number)[] = []
    const add = (condition: string, value: string | number) => {
      where.push(condition)
      values.push(value)
    }
    if (filter.search) add("installations.id LIKE ? ESCAPE '\\'", `${filter.search.toLowerCase().replace(/[\\%_]/g, '\\$&')}%`)
    if (filter.activity === 'active') add('last_seen_at >= ?', this.now() - 7 * DAY)
    if (filter.activity === 'inactive') add('last_seen_at < ?', this.now() - 30 * DAY)
    if (filter.language) add('language = ?', filter.language)
    if (filter.appVersion) add('app_version = ?', filter.appVersion)
    const order = { lastSeen: 'last_seen_at', firstSeen: 'first_seen_at', drawings: 'drawings', tokens: 'tokens' }[filter.sort]
    return {
      total: this.one(`SELECT count(*) AS n FROM installations WHERE ${where.join(' AND ')}`, ...values).n,
      pageSize: PAGE_SIZE,
      items: this.all(
        `SELECT ${USER_COLUMNS} FROM installations LEFT JOIN events ON installation_id = installations.id
         WHERE ${where.join(' AND ')} GROUP BY installations.id ORDER BY ${order} DESC, installations.id LIMIT ${PAGE_SIZE} OFFSET ?`,
        ...values,
        filter.page * PAGE_SIZE,
      ),
      languages: this.all('SELECT DISTINCT language AS name FROM installations ORDER BY 1').map((row) => row.name),
      appVersions: this.all('SELECT DISTINCT app_version AS name FROM installations ORDER BY 1 DESC').map((row) => row.name),
    }
  }

  user(id: string, range: Range) {
    const user = this.db
      .prepare(
        `SELECT ${USER_COLUMNS}, count(*) FILTER (WHERE type = 'open') AS opens, count(*) FILTER (WHERE type = 'canvas') AS canvasRuns
         FROM installations LEFT JOIN events ON installation_id = installations.id WHERE installations.id = ? GROUP BY installations.id`,
      )
      .get(id) as Row | undefined
    if (!user) return undefined
    const qualities = this.all(
      "SELECT quality AS name, count(*) AS count FROM events WHERE installation_id = ? AND outcome = 'COMPLETED' AND quality IS NOT NULL GROUP BY 1",
      id,
    )
    return { ...user, daily: this.daily(range, id), qualities }
  }

  /** Every attempt to create a drawing, newest first. */
  drawings(filter: DrawingFilter) {
    const where = ["type = 'generation'"]
    const values: (string | number)[] = []
    if (filter.days) {
      where.push('at >= ?')
      values.push(this.start({ days: filter.days, offset: filter.offset }))
    }
    if (filter.source) where.push(`template_id IS ${filter.source === 'photo' ? '' : 'NOT '}NULL`)
    for (const [column, value] of [
      ['quality', filter.quality],
      ['style', filter.style],
      ['outcome', filter.outcome],
      ['template_id', filter.templateId],
      ['installation_id', filter.userId],
    ] as const) {
      if (!value) continue
      where.push(`${column} = ?`)
      values.push(value)
    }
    return {
      total: this.one(`SELECT count(*) AS n FROM events WHERE ${where.join(' AND ')}`, ...values).n,
      pageSize: PAGE_SIZE,
      items: this.all(
        `SELECT events.id, installation_id AS userId, at, template_id AS templateId, templates.name AS templateName, style,
                events.complexity, quality, outcome, tokens, events.strokes, duration_millis AS durationMillis
         FROM events LEFT JOIN templates ON templates.id = template_id
         WHERE ${where.join(' AND ')}
         ORDER BY at DESC, events.id LIMIT ${PAGE_SIZE} OFFSET ?`,
        ...values,
        filter.page * PAGE_SIZE,
      ),
    }
  }

  /** How each quality level performs, for photos that were drawn in [range]. */
  qualities(range: Range) {
    return this.all(
      `SELECT quality AS name,
              count(*) AS attempts,
              count(*) FILTER (WHERE outcome = 'COMPLETED') AS count,
              count(*) FILTER (WHERE outcome = 'FAILED') AS failures,
              avg(duration_millis) FILTER (WHERE outcome = 'COMPLETED') AS averageMillis,
              avg(strokes) FILTER (WHERE outcome = 'COMPLETED') AS averageStrokes,
              sum(tokens) AS tokens
       FROM events WHERE type = 'generation' AND quality IS NOT NULL AND at >= ? GROUP BY 1`,
      this.start(range),
    )
  }

  /** Use of every template, by id. */
  templateUse(range: Range): Map<string, { drawings: number; recentDrawings: number; users: number }> {
    const rows = this.all(
      `SELECT template_id AS id, count(*) AS drawings, count(*) FILTER (WHERE at >= ?) AS recentDrawings,
              count(DISTINCT installation_id) AS users
       FROM events WHERE outcome = 'COMPLETED' AND template_id IS NOT NULL GROUP BY 1`,
      this.start(range),
    )
    return new Map(rows.map(({ id, ...use }) => [String(id), use as { drawings: number; recentDrawings: number; users: number }]))
  }
}

const USER_COLUMNS = `installations.id, first_seen_at AS firstSeenAt, last_seen_at AS lastSeenAt, app_version AS appVersion,
  android_version AS androidVersion, language, token_balance AS tokenBalance,
  count(*) FILTER (WHERE outcome = 'COMPLETED') AS drawings, coalesce(sum(tokens), 0) AS tokens`
