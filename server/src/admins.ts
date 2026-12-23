import { createHash, randomBytes, scrypt, timingSafeEqual } from 'node:crypto'
import { promisify } from 'node:util'
import type { Database } from './database.js'

export type Role = 'admin' | 'viewer'
export interface Admin {
  id: number
  username: string
  role: Role
}

export const MIN_PASSWORD_LENGTH = 12
export const SESSION_MILLIS = 12 * 60 * 60 * 1000

const deriveKey = promisify<string, Buffer, number, object, Buffer>(scrypt)
const COST = { N: 2 ** 15, r: 8, p: 1, maxmem: 64 * 1024 * 1024 }

export const sha256 = (value: string) => createHash('sha256').update(value).digest('hex')

async function hashPassword(password: string): Promise<string> {
  const salt = randomBytes(16)
  const key = await deriveKey(password.normalize('NFKC'), salt, 32, COST)
  return `${salt.toString('base64')}.${key.toString('base64')}`
}

async function matches(password: string, hash: string): Promise<boolean> {
  const [salt = '', key = ''] = hash.split('.')
  const expected = Buffer.from(key, 'base64')
  const actual = await deriveKey(password.normalize('NFKC'), Buffer.from(salt, 'base64'), 32, COST)
  return expected.length === actual.length && timingSafeEqual(expected, actual)
}

/** Dashboard accounts and their sessions. Accounts are created on the server with the command line tool only. */
export class Admins {
  /** Compared with when the user name is unknown, so that takes just as long as a wrong password. */
  private readonly decoy = hashPassword(randomBytes(16).toString('hex'))

  constructor(
    private readonly db: Database,
    private readonly now: () => number = Date.now,
  ) {}

  async create(username: string, password: string, role: Role): Promise<void> {
    if (!/^[\w.@-]{3,64}$/.test(username)) throw new Error('A user name has 3 to 64 letters, digits or . _ @ -')
    requireStrong(password)
    if (this.list().some((admin) => admin.username.toLowerCase() === username.toLowerCase())) {
      throw new Error(`${username} already exists`)
    }
    this.db
      .prepare('INSERT INTO admins (username, password_hash, role, created_at) VALUES (?, ?, ?, ?)')
      .run(username, await hashPassword(password), role, this.now())
  }

  list(): Admin[] {
    return this.db.prepare('SELECT id, username, role FROM admins ORDER BY username').all() as unknown as Admin[]
  }

  remove(username: string): boolean {
    return this.db.prepare('DELETE FROM admins WHERE username = ?').run(username).changes === 1
  }

  /** Signs the account out everywhere. Returns false when there is no such account. */
  async setPassword(username: string, password: string): Promise<boolean> {
    requireStrong(password)
    const hash = await hashPassword(password)
    const { changes } = this.db.prepare('UPDATE admins SET password_hash = ? WHERE username = ?').run(hash, username)
    this.db.prepare('DELETE FROM sessions WHERE admin_id = (SELECT id FROM admins WHERE username = ?)').run(username)
    return changes === 1
  }

  async verify(username: string, password: string): Promise<Admin | undefined> {
    const row = this.db.prepare('SELECT id, username, role, password_hash FROM admins WHERE username = ?').get(username) as
      | (Admin & { password_hash: string })
      | undefined
    const isRight = await matches(password, row?.password_hash ?? (await this.decoy))
    return row && isRight ? { id: row.id, username: row.username, role: row.role } : undefined
  }

  /** Returns the token for the cookie. The database only keeps its hash. */
  startSession(admin: Admin): string {
    const token = randomBytes(32).toString('base64url')
    this.db.prepare('DELETE FROM sessions WHERE expires_at <= ?').run(this.now())
    this.db
      .prepare('INSERT INTO sessions (token_hash, admin_id, expires_at) VALUES (?, ?, ?)')
      .run(sha256(token), admin.id, this.now() + SESSION_MILLIS)
    return token
  }

  forSession(token: string): Admin | undefined {
    return this.db
      .prepare(
        `SELECT admins.id, username, role FROM sessions JOIN admins ON admins.id = admin_id
         WHERE token_hash = ? AND expires_at > ?`,
      )
      .get(sha256(token), this.now()) as Admin | undefined
  }

  endSession(token: string): void {
    this.db.prepare('DELETE FROM sessions WHERE token_hash = ?').run(sha256(token))
  }
}

function requireStrong(password: string) {
  if (password.length < MIN_PASSWORD_LENGTH) throw new Error(`The password needs at least ${MIN_PASSWORD_LENGTH} characters`)
  if (password.length > 200) throw new Error('The password is too long')
}
