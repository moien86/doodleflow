import { mkdirSync } from 'node:fs'
import { dirname } from 'node:path'
import { DatabaseSync } from 'node:sqlite'

export type Database = DatabaseSync

/** One entry per version. Only ever append. */
const MIGRATIONS = [
  `
  CREATE TABLE installations (
    id              TEXT PRIMARY KEY,
    secret_hash     TEXT NOT NULL,
    first_seen_at   INTEGER NOT NULL,
    last_seen_at    INTEGER NOT NULL,
    app_version     TEXT NOT NULL,
    android_version TEXT NOT NULL,
    language        TEXT NOT NULL,
    token_balance   INTEGER            -- null in builds with unlimited tokens
  ) STRICT;
  CREATE INDEX installations_last_seen ON installations (last_seen_at);

  CREATE TABLE events (
    installation_id TEXT NOT NULL REFERENCES installations (id) ON DELETE CASCADE,
    id              TEXT NOT NULL,
    type            TEXT NOT NULL,     -- open, generation, canvas
    at              INTEGER NOT NULL,
    template_id     TEXT,              -- null when a photo was drawn
    style           TEXT,
    complexity      TEXT,
    quality         TEXT,              -- null for templates
    outcome         TEXT,
    tokens          INTEGER NOT NULL DEFAULT 0,
    strokes         INTEGER NOT NULL DEFAULT 0,
    duration_millis INTEGER,
    PRIMARY KEY (installation_id, id)
  ) STRICT;
  CREATE INDEX events_at ON events (at);
  CREATE INDEX events_installation ON events (installation_id, at);
  CREATE INDEX events_template ON events (template_id, at) WHERE template_id IS NOT NULL;

  CREATE TABLE templates (
    id           TEXT PRIMARY KEY,
    name         TEXT NOT NULL,
    category     TEXT NOT NULL,
    complexity   TEXT NOT NULL,
    is_premium   INTEGER NOT NULL,
    aspect_ratio REAL NOT NULL,
    strokes      TEXT NOT NULL,        -- one stroke per line, as in templates.txt
    position     INTEGER NOT NULL,
    is_published INTEGER NOT NULL,
    updated_at   INTEGER NOT NULL
  ) STRICT;
  -- Templates of the app that were added once, so a deleted one does not come back.
  CREATE TABLE seeded_templates (id TEXT PRIMARY KEY) STRICT;

  CREATE TABLE admins (
    id            INTEGER PRIMARY KEY,
    username      TEXT NOT NULL UNIQUE COLLATE NOCASE,
    password_hash TEXT NOT NULL,
    role          TEXT NOT NULL CHECK (role IN ('admin', 'viewer')),
    created_at    INTEGER NOT NULL
  ) STRICT;
  CREATE TABLE sessions (
    token_hash TEXT PRIMARY KEY,
    admin_id   INTEGER NOT NULL REFERENCES admins (id) ON DELETE CASCADE,
    expires_at INTEGER NOT NULL
  ) STRICT;
  `,
  `
  CREATE TABLE purchases (
    token         TEXT PRIMARY KEY,
    product_id    TEXT NOT NULL,
    purchased_at  INTEGER NOT NULL,
    ends_at       INTEGER NOT NULL,
    price         INTEGER,            -- in Toman when it was reported; null when the server did not know it
    first_seen_at INTEGER NOT NULL,
    last_seen_at  INTEGER NOT NULL,
    is_refunded   INTEGER NOT NULL DEFAULT 0,
    checked_at    INTEGER             -- when Myket last confirmed it
  ) STRICT;
  CREATE INDEX purchases_purchased ON purchases (purchased_at);
  CREATE INDEX purchases_ends ON purchases (ends_at);
  `,
]

export function openDatabase(path: string): Database {
  if (path !== ':memory:') mkdirSync(dirname(path), { recursive: true })
  const db = new DatabaseSync(path)
  db.exec('PRAGMA journal_mode = WAL; PRAGMA synchronous = NORMAL; PRAGMA foreign_keys = ON; PRAGMA busy_timeout = 5000')
  const { user_version: version } = db.prepare('PRAGMA user_version').get() as { user_version: number }
  if (version > MIGRATIONS.length) throw new Error(`The database is from a newer version of the server (${version}).`)
  for (let next = version; next < MIGRATIONS.length; next++) {
    transaction(db, () => {
      db.exec(MIGRATIONS[next]!)
      db.exec(`PRAGMA user_version = ${next + 1}`)
    })
  }
  return db
}

export function transaction<T>(db: Database, work: () => T): T {
  db.exec('BEGIN IMMEDIATE')
  try {
    const result = work()
    db.exec('COMMIT')
    return result
  } catch (error) {
    db.exec('ROLLBACK')
    throw error
  }
}
