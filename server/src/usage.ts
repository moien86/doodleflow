import { timingSafeEqual } from 'node:crypto'
import { sha256 } from './admins.js'
import { type Database, transaction } from './database.js'
import { COMPLEXITIES, OUTCOMES, QUALITIES, STYLES } from './domain.js'

export interface Report {
  appVersion: string
  androidVersion: string
  language: string
  tokenBalance: number | null
  events: ReportedEvent[]
}

interface ReportedEvent {
  id: string
  at: number
  type: 'open' | 'generation' | 'canvas'
  templateId?: string | null
  style?: string
  complexity?: string
  quality?: string | null
  outcome?: string
  tokens?: number
  strokes?: number
  durationMillis?: number
}

const count = (maximum: number) => ({ type: 'integer', minimum: 0, maximum })

export const reportSchema = {
  type: 'object',
  required: ['appVersion', 'androidVersion', 'language', 'tokenBalance', 'events'],
  properties: {
    appVersion: { type: 'string', maxLength: 32 },
    androidVersion: { type: 'string', maxLength: 32 },
    language: { type: 'string', maxLength: 16 },
    tokenBalance: { ...count(1e9), nullable: true },
    events: {
      type: 'array',
      maxItems: 200,
      items: {
        type: 'object',
        required: ['id', 'at', 'type'],
        properties: {
          id: { type: 'string', minLength: 8, maxLength: 64 },
          at: { type: 'integer' },
          type: { enum: ['open', 'generation', 'canvas'] },
          templateId: { type: 'string', maxLength: 64, nullable: true },
          style: { enum: [...STYLES] },
          complexity: { enum: [...COMPLEXITIES] },
          quality: { enum: [...QUALITIES, null] },
          outcome: { enum: [...OUTCOMES] },
          tokens: count(100_000),
          strokes: count(1_000_000),
          durationMillis: count(86_400_000),
        },
        if: { properties: { type: { const: 'generation' } } },
        then: { required: ['style', 'complexity', 'outcome', 'tokens', 'strokes', 'durationMillis'] },
      },
    },
  },
} as const

const MAX_AGE_MILLIS = 180 * 24 * 60 * 60 * 1000

/** What the apps report. An installation proves that it is itself with the secret from its first report. */
export class Usage {
  constructor(
    private readonly db: Database,
    private readonly now: () => number = Date.now,
  ) {}

  /** False when [secret] is not the one [id] was registered with. */
  accept(id: string, secret: string, report: Report): boolean {
    return transaction(this.db, () => {
      const known = this.isKnown(id, secret)
      if (known === false) return false
      const now = this.now()
      if (known === undefined) {
        this.db
          .prepare(
            `INSERT INTO installations (id, secret_hash, first_seen_at, last_seen_at, app_version, android_version, language)
             VALUES (?, ?, ?, ?, '', '', '')`,
          )
          .run(id, sha256(secret), now, now)
      }
      this.db
        .prepare(
          `UPDATE installations SET last_seen_at = ?, app_version = ?, android_version = ?, language = ?, token_balance = ?
           WHERE id = ?`,
        )
        .run(now, report.appVersion, report.androidVersion, report.language, report.tokenBalance, id)
      // A repeated report contains events that are already here.
      const insert = this.db.prepare(
        `INSERT OR IGNORE INTO events
           (installation_id, id, type, at, template_id, style, complexity, quality, outcome, tokens, strokes, duration_millis)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      )
      for (const event of report.events) {
        // Phones with a wrong clock must not reach into the future or the distant past.
        const at = event.at > now || event.at < now - MAX_AGE_MILLIS ? now : event.at
        const isGeneration = event.type === 'generation'
        insert.run(
          id,
          event.id,
          event.type,
          at,
          (isGeneration && event.templateId) || null,
          (isGeneration && event.style) || null,
          (isGeneration && event.complexity) || null,
          (isGeneration && event.quality) || null,
          (isGeneration && event.outcome) || null,
          isGeneration ? event.tokens! : 0,
          event.type === 'open' ? 0 : (event.strokes ?? 0),
          isGeneration ? event.durationMillis! : null,
        )
      }
      return true
    })
  }

  /** False when [secret] is wrong. An installation that is not known has nothing to forget, which is fine. */
  forget(id: string, secret: string): boolean {
    if (this.isKnown(id, secret) === false) return false
    this.delete(id)
    return true
  }

  delete(id: string): boolean {
    return this.db.prepare('DELETE FROM installations WHERE id = ?').run(id).changes === 1
  }

  /** Undefined when there is no such installation. */
  private isKnown(id: string, secret: string): boolean | undefined {
    const row = this.db.prepare('SELECT secret_hash FROM installations WHERE id = ?').get(id) as { secret_hash: string } | undefined
    return row && timingSafeEqual(Buffer.from(row.secret_hash), Buffer.from(sha256(secret)))
  }
}
