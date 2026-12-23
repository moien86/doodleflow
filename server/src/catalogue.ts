import { createHash } from 'node:crypto'
import { type Database, transaction } from './database.js'
import { BRUSHES, CATEGORIES, COMPLEXITIES, COORDINATE_SCALE, INKS } from './domain.js'

export interface Template {
  id: string
  name: string
  category: string
  complexity: string
  isPremium: boolean
  aspectRatio: number
  /** One stroke per line: colour, brush, then points, as described at the top of templates.txt. */
  strokes: string
  isPublished: boolean
}

export const templateSchema = {
  type: 'object',
  required: ['name', 'category', 'complexity', 'isPremium', 'aspectRatio', 'strokes', 'isPublished'],
  additionalProperties: false,
  properties: {
    name: { type: 'string', minLength: 1, maxLength: 40 },
    category: { enum: [...CATEGORIES] },
    complexity: { enum: [...COMPLEXITIES] },
    isPremium: { type: 'boolean' },
    aspectRatio: { type: 'number', minimum: 0.2, maximum: 5 },
    strokes: { type: 'string', minLength: 1, maxLength: 800_000 },
    isPublished: { type: 'boolean' },
  },
} as const

export class InvalidTemplate extends Error {}

const COLUMNS =
  'id, name, category, complexity, is_premium AS isPremium, aspect_ratio AS aspectRatio, strokes, is_published AS isPublished'

/** The templates the apps download. */
export class Catalogue {
  private published?: { text: string; etag: string }

  constructor(
    private readonly db: Database,
    private readonly now: () => number = Date.now,
  ) {}

  /** Adds the templates of [text] that were never added before. Returns how many. */
  seed(text: string): number {
    return transaction(this.db, () => {
      let added = 0
      for (const template of parseCatalogue(text)) {
        const isNew = this.db.prepare('INSERT OR IGNORE INTO seeded_templates (id) VALUES (?)').run(template.id).changes === 1
        if (!isNew || this.get(template.id)) continue
        this.insert(template)
        added++
      }
      return added
    })
  }

  list(): Template[] {
    return this.db.prepare(`SELECT ${COLUMNS} FROM templates ORDER BY position`).all().map(toTemplate)
  }

  get(id: string): Template | undefined {
    const row = this.db.prepare(`SELECT ${COLUMNS} FROM templates WHERE id = ?`).get(id)
    return row && toTemplate(row)
  }

  /** Puts a new template at the top of the list and returns its id, made from the name. */
  create(content: Omit<Template, 'id'>): string {
    const checked = check(content)
    const base = checked.name.toLowerCase().normalize('NFKD').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 40) || 'template'
    return transaction(this.db, () => {
      let id = base
      // Ids of deleted templates stay reserved: statistics and saved drawings still refer to them.
      const isTaken = this.db.prepare(
        `SELECT 1 FROM templates WHERE id = ?1 UNION SELECT 1 FROM seeded_templates WHERE id = ?1
         UNION SELECT 1 FROM events WHERE template_id = ?1`,
      )
      for (let n = 2; isTaken.get(id); n++) id = `${base}-${n}`
      this.insert({ id, ...checked })
      this.db.prepare('INSERT INTO seeded_templates (id) VALUES (?)').run(id)
      this.moveToTop(id)
      return id
    })
  }

  update(id: string, content: Omit<Template, 'id'>): boolean {
    const t = check(content)
    const { changes } = this.db
      .prepare(
        `UPDATE templates SET name = ?, category = ?, complexity = ?, is_premium = ?, aspect_ratio = ?, strokes = ?,
           is_published = ?, updated_at = ? WHERE id = ?`,
      )
      .run(t.name, t.category, t.complexity, Number(t.isPremium), t.aspectRatio, t.strokes, Number(t.isPublished), this.now(), id)
    this.published = undefined
    return changes === 1
  }

  delete(id: string): boolean {
    this.published = undefined
    return this.db.prepare('DELETE FROM templates WHERE id = ?').run(id).changes === 1
  }

  /** The app features the first templates on its home screen, so the order matters. */
  moveToTop(id: string): boolean {
    this.published = undefined
    return (
      this.db.prepare('UPDATE templates SET position = (SELECT min(position) - 1 FROM templates) WHERE id = ?').run(id).changes === 1
    )
  }

  /** What `GET /v1/templates` answers, in the format of the app's own templates.txt. */
  publish(): { text: string; etag: string } {
    if (!this.published) {
      const text = this.list()
        .filter((t) => t.isPublished)
        .map((t) => `T|${t.id}|${t.name}|${t.category}|${t.complexity}|${t.isPremium ? 1 : 0}|${t.aspectRatio.toFixed(4)}\n${t.strokes}\n`)
        .join('')
      this.published = { text, etag: `"${createHash('sha256').update(text).digest('hex').slice(0, 32)}"` }
    }
    return this.published
  }

  private insert(t: Template) {
    this.published = undefined
    this.db
      .prepare(
        `INSERT INTO templates (id, name, category, complexity, is_premium, aspect_ratio, strokes, is_published, updated_at, position)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, (SELECT coalesce(max(position), 0) + 1 FROM templates))`,
      )
      .run(t.id, t.name, t.category, t.complexity, Number(t.isPremium), t.aspectRatio, t.strokes, Number(t.isPublished), this.now())
  }
}

const toTemplate = (row: Record<string, unknown>) =>
  ({ ...row, isPremium: row.isPremium === 1, isPublished: row.isPublished === 1 }) as Template

export function parseCatalogue(text: string): Template[] {
  const templates: Template[] = []
  for (const line of text.split('\n')) {
    if (!line.trim() || line.startsWith('#')) continue
    if (line.startsWith('T|')) {
      const [, id = '', name = '', category = '', complexity = '', premium, ratio] = line.trim().split('|')
      const aspectRatio = Number(ratio)
      templates.push({ id, name, category, complexity, isPremium: premium === '1', aspectRatio, strokes: '', isPublished: true })
    } else {
      const template = templates.at(-1)
      if (template) template.strokes += (template.strokes && '\n') + line.trim()
    }
  }
  return templates
}

/** One broken template would be skipped by the app, so it must not get into the catalogue in the first place. */
function check(content: Omit<Template, 'id'>): Omit<Template, 'id'> {
  const name = content.name.trim()
  if (!name || /[|\p{Cc}]/u.test(name)) throw new InvalidTemplate('The name must not be empty or contain | or line breaks.')
  const lines = content.strokes.trim().split('\n').map((line) => line.trim())
  if (lines.length > 2000) throw new InvalidTemplate('A template can have at most 2000 strokes.')
  lines.forEach((line, index) => {
    const [color, brush, ...points] = line.split(' ')
    const isValid =
      isBelow(color, INKS) &&
      isBelow(brush, BRUSHES) &&
      points.length >= 2 &&
      points.every((point) => {
        const [x, y, ...rest] = point.split(',')
        return rest.length === 0 && isBelow(x, COORDINATE_SCALE + 1) && isBelow(y, COORDINATE_SCALE + 1)
      })
    if (!isValid) throw new InvalidTemplate(`Stroke ${index + 1} is not valid.`)
  })
  return { ...content, name, strokes: lines.join('\n') }
}

const isBelow = (value: string | undefined, limit: number) => value !== undefined && /^\d{1,4}$/.test(value) && Number(value) < limit
