import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { generateKeyPairSync, randomUUID, sign } from 'node:crypto'
import type { FastifyInstance } from 'fastify'
import { afterEach, beforeEach, describe, expect, test } from 'vitest'
import { Admins } from '../src/admins.js'
import { buildApp } from '../src/app.js'
import { Catalogue, parseCatalogue } from '../src/catalogue.js'
import { readConfig } from '../src/config.js'
import { type Database, openDatabase } from '../src/database.js'

const ORIGIN = 'https://admin.test'
const DAY = 86_400_000
const START = Date.UTC(2026, 5, 15, 12)
const SHIPPED = readFileSync(new URL('../../core/data/src/main/assets/templates.txt', import.meta.url), 'utf8')

let db: Database
let app: FastifyInstance
let now: number

beforeEach(async () => {
  now = START
  db = openDatabase(':memory:')
  app = await buildApp({ db, publicOrigin: ORIGIN, now: () => now })
})
afterEach(async () => {
  await app.close()
  db.close()
})

async function signIn(role: 'admin' | 'viewer' = 'admin') {
  const username = `${role}-user`
  await new Admins(db, () => now).create(username, 'correct horse battery', role)
  const response = await login(username, 'correct horse battery')
  const cookie = String(response.headers['set-cookie']).split(';')[0]!
  const call = (method: 'GET' | 'POST' | 'PUT' | 'DELETE', url: string, payload?: object, headers = {}) =>
    app.inject({ method, url, payload, headers: { cookie, origin: ORIGIN, ...headers } })
  return { cookie, call, get: async (url: string) => (await call('GET', url)).json() }
}

const login = (username: string, password: string, headers = {}) =>
  app.inject({ method: 'POST', url: '/api/login', payload: { username, password }, headers: { origin: ORIGIN, ...headers } })

const generation = (more = {}) => ({
  id: randomUUID(), at: now, type: 'generation', templateId: null, style: 'SKETCH', complexity: 'MEDIUM', quality: 'MAX',
  outcome: 'COMPLETED', tokens: 40, strokes: 500, durationMillis: 2000, ...more,
})

function phone() {
  const id = randomUUID()
  const authorization = `Bearer ${id}.${randomUUID()}`
  return {
    id,
    report: (events: object[], more = {}) =>
      app.inject({
        method: 'POST', url: '/v1/usage', headers: { authorization },
        payload: { appVersion: '0.3.0', androidVersion: '14', language: 'fa', tokenBalance: 60, events, ...more },
      }),
    forget: () => app.inject({ method: 'DELETE', url: '/v1/usage', headers: { authorization } }),
  }
}

describe('premium', () => {
  const keys = generateKeyPairSync('rsa', { modulusLength: 2048 })
  const receipt = (more = {}) =>
    JSON.stringify({ orderId: '1', packageName: 'com.doodleflow', productId: 'premium_monthly', purchaseTime: START, purchaseState: 0, purchaseToken: 'token-1', ...more })
  const signature = (text: string) => sign('RSA-SHA1', Buffer.from(text), keys.privateKey).toString('base64')
  const check = async (text: string, signed = signature(text)) =>
    (await app.inject({ method: 'POST', url: '/v1/purchases', payload: { receipt: text, signature: signed } })).statusCode
  let answer: () => Response
  let asked: { url: string; token: string }[]

  const open = async (accessToken?: string) => {
    await app.close()
    const publicKey = keys.publicKey
    asked = []
    app = await buildApp({
      db, publicOrigin: ORIGIN, now: () => now,
      store: { publicKey, packageName: 'com.doodleflow', accessToken, prices: { premium_monthly: 99_000 } },
      request: async (url, init) => {
        asked.push({ url: String(url), token: (init!.headers as Record<string, string>)['X-Access-Token']! })
        return answer()
      },
    })
  }

  test('without a key nothing is decided', async () => {
    expect(await check(receipt())).toBe(503)
  })

  test('only a running plan of this app with a real signature is accepted', async () => {
    await open()
    expect(await check(receipt())).toBe(204)
    expect(await check(receipt({ purchaseTime: START + 1 }), signature(receipt()))).toBe(402)
    expect(await check('no json', 'no signature')).toBe(402)
    for (const wrong of [{ packageName: 'com.other' }, { productId: 'coins' }, { productId: 'constructor' }, { purchaseState: 1 }, { purchaseToken: '' }]) {
      expect(await check(receipt(wrong)), JSON.stringify(wrong)).toBe(402)
    }
    now = START + 30 * DAY - 1
    expect(await check(receipt())).toBe(204)
    now += 1
    expect(await check(receipt())).toBe(402)
  })

  test('a refund is found, and a silent Myket changes nothing', async () => {
    await open('secret')
    answer = () => new Response('busy', { status: 500 })
    expect(await check(receipt())).toBe(204)
    answer = () => Response.json({ purchaseState: 0 })
    expect(await check(receipt())).toBe(204)
    expect(asked[1]).toEqual({ url: 'https://developer.myket.ir/api/applications/com.doodleflow/purchases/products/premium_monthly/tokens/token-1', token: 'secret' })
    answer = () => Response.json({ purchaseState: 1 })
    expect(await check(receipt())).toBe(204)
    expect(asked).toHaveLength(2)
    now += DAY
    expect(await check(receipt())).toBe(402)
    expect(await check(receipt())).toBe(402)
    const { get } = await signIn()
    expect(await get('/api/premium')).toMatchObject({ active: 0, total: 1, current: { sales: 0, income: 0 }, items: [{ isRefunded: true }] })
  })

  test('the dashboard counts each purchase once', async () => {
    await open()
    await check(receipt())
    await check(receipt())
    await check(receipt({ purchaseToken: 'token-2', productId: 'premium_yearly' }))
    await check(receipt({ purchaseToken: 'token-3', purchaseTime: START - 40 * DAY }))
    const { get } = await signIn()
    const data = await get('/api/premium?days=30')
    expect(data).toMatchObject({ isConfigured: true, active: 2, total: 3, withoutPrice: 1, current: { sales: 2, income: 99_000 }, previous: { sales: 1, income: 99_000 } })
    expect(data.items[2]).toMatchObject({ productId: 'premium_monthly', endsAt: START - 10 * DAY, price: 99_000 })
  })

  test('settings with mistakes stop the server', () => {
    const base = { PUBLIC_URL: ORIGIN, MYKET_PUBLIC_KEY: keys.publicKey.export({ format: 'der', type: 'spki' }).toString('base64') }
    expect(readConfig({ ...base, PRICE_MONTHLY: '99000' }).store).toMatchObject({ packageName: 'com.doodleflow', prices: { premium_monthly: 99_000 } })
    expect(readConfig({ PUBLIC_URL: ORIGIN }).store).toBeUndefined()
    expect(() => readConfig({ ...base, MYKET_PUBLIC_KEY: 'abc' })).toThrow('MYKET_PUBLIC_KEY')
    expect(() => readConfig({ ...base, PRICE_MONTHLY: '99,000' })).toThrow('PRICE_MONTHLY')
  })
})

describe('signing in', () => {
  test('nothing in the dashboard API is readable without a session', async () => {
    for (const url of ['/api/me', '/api/overview', '/api/users', `/api/users/${randomUUID()}`, '/api/drawings', '/api/qualities', '/api/templates', '/api/premium']) {
      expect((await app.inject(url)).statusCode, url).toBe(401)
      expect((await app.inject({ url, headers: { cookie: '__Host-doodleflow=guess' } })).statusCode, url).toBe(401)
    }
    const change = await app.inject({ method: 'DELETE', url: '/api/templates/x', headers: { origin: ORIGIN } })
    expect(change.statusCode).toBe(401)
  })

  test('the cookie is out of reach for scripts and other sites', async () => {
    await new Admins(db).create('someone', 'correct horse battery', 'admin')
    const cookie = String((await login('someone', 'correct horse battery')).headers['set-cookie'])
    for (const part of ['__Host-', 'HttpOnly', 'Secure', 'SameSite=Strict', 'Path=/']) expect(cookie).toContain(part)
    // Neither the token nor the password is in the database.
    const stored = JSON.stringify([db.prepare('SELECT * FROM sessions').all(), db.prepare('SELECT * FROM admins').all()])
    expect(stored).not.toContain(cookie.split(';')[0]!.split('=')[1])
    expect(stored).not.toContain('correct horse')
  })

  test('wrong passwords and unknown users look the same, and guessing is limited', async () => {
    await new Admins(db).create('someone', 'correct horse battery', 'admin')
    const wrong = await login('someone', 'wrong')
    const unknown = await login('nobody', 'wrong')
    expect(wrong.statusCode).toBe(401)
    expect(unknown.json()).toEqual(wrong.json())
    for (let i = 0; i < 8; i++) await login('someone', 'wrong')
    expect((await login('someone', 'correct horse battery')).statusCode).toBe(429)
    // The proxy says who the visitor is, so one attacker does not lock out everybody.
    expect((await login('someone', 'correct horse battery', { 'x-forwarded-for': '203.0.113.9' })).statusCode).toBe(200)
  })

  test('requests from other sites are refused', async () => {
    const { call } = await signIn()
    expect((await call('POST', '/api/templates/x/top', undefined, { origin: 'https://evil.test' })).statusCode).toBe(403)
    expect((await login('admin-user', 'correct horse battery', { origin: 'https://evil.test' })).statusCode).toBe(403)
  })

  test('sessions end by signing out, by time and when the password changes', async () => {
    const { call, cookie } = await signIn()
    now += 12 * 3_600_000 + 1
    expect((await call('GET', '/api/me')).statusCode).toBe(401)
    now = START
    expect((await call('GET', '/api/me')).statusCode).toBe(200)

    expect((await call('POST', '/api/password', { current: 'wrong', next: 'a brand new password' })).statusCode).toBe(400)
    const changed = await call('POST', '/api/password', { current: 'correct horse battery', next: 'a brand new password' })
    expect(changed.statusCode).toBe(204)
    expect((await call('GET', '/api/me')).statusCode).toBe(401)
    const fresh = String(changed.headers['set-cookie']).split(';')[0]!
    expect(fresh).not.toBe(cookie)
    expect((await app.inject({ url: '/api/me', headers: { cookie: fresh } })).statusCode).toBe(200)
    await app.inject({ method: 'POST', url: '/api/logout', headers: { cookie: fresh, origin: ORIGIN } })
    expect((await app.inject({ url: '/api/me', headers: { cookie: fresh } })).statusCode).toBe(401)
  })

  test('a viewer can look but not touch', async () => {
    new Catalogue(db).seed(SHIPPED)
    const device = phone()
    await device.report([generation()])
    const { call } = await signIn('viewer')
    expect((await call('GET', '/api/users')).statusCode).toBe(200)
    expect((await call('DELETE', `/api/users/${device.id}`)).statusCode).toBe(403)
    expect((await call('DELETE', '/api/templates/cute-cat')).statusCode).toBe(403)
    expect((await call('POST', '/api/templates/cute-cat/top')).statusCode).toBe(403)
    expect((await call('POST', '/api/password', { current: 'correct horse battery', next: 'a brand new password' })).statusCode).toBe(204)
  })

  test('weak passwords and strange names are refused', async () => {
    const admins = new Admins(db)
    await expect(admins.create('someone', 'short', 'admin')).rejects.toThrow('12')
    await expect(admins.create('a b', 'correct horse battery', 'admin')).rejects.toThrow()
    await admins.create('someone', 'correct horse battery', 'admin')
    await expect(admins.create('SomeOne', 'correct horse battery', 'admin')).rejects.toThrow('exists')
  })
})

describe('reports from the app', () => {
  test('are counted once and only accepted from the same installation', async () => {
    const device = phone()
    const event = generation()
    expect((await device.report([event])).statusCode).toBe(204)
    expect((await device.report([event, generation()])).statusCode).toBe(204)
    const thief = await app.inject({
      method: 'POST', url: '/v1/usage', headers: { authorization: `Bearer ${device.id}.${randomUUID()}` },
      payload: { appVersion: '1', androidVersion: '1', language: 'x', tokenBalance: 0, events: [generation()] },
    })
    expect(thief.statusCode).toBe(401)
    const { get } = await signIn()
    const { items, total } = await get('/api/users')
    expect(total).toBe(1)
    expect(items[0]).toMatchObject({ id: device.id, drawings: 2, tokens: 80, language: 'fa', tokenBalance: 60 })
  })

  test('must make sense', async () => {
    const device = phone()
    for (const bad of [{ type: 'other' }, { style: 'OIL' }, { quality: 'BEST' }, { tokens: -5 }, { outcome: undefined }, { id: '' }]) {
      expect((await device.report([generation(bad)])).statusCode, JSON.stringify(bad)).toBe(400)
    }
    expect((await app.inject({ method: 'POST', url: '/v1/usage', payload: {} })).statusCode).toBe(400)
    expect(db.prepare('SELECT count(*) AS n FROM installations').get()).toEqual({ n: 0 })
  })

  test('builds with unlimited tokens have no balance', async () => {
    const device = phone()
    expect((await device.report([{ id: randomUUID(), at: now, type: 'open' }], { tokenBalance: null })).statusCode).toBe(204)
    expect((await (await signIn()).get(`/api/users/${device.id}`)).tokenBalance).toBeNull()
  })

  test('from a phone with a wrong clock are filed under today', async () => {
    const device = phone()
    await device.report([generation({ at: now + 400 * DAY }), generation({ at: 0 })])
    const { daily } = await (await signIn()).get('/api/overview?days=7')
    expect(daily.at(-1)).toMatchObject({ date: '2026-06-15', photos: 2 })
  })

  test('can be withdrawn completely', async () => {
    const device = phone()
    await device.report([generation()])
    expect((await device.forget()).statusCode).toBe(204)
    expect((await device.forget()).statusCode).toBe(204)
    expect(db.prepare('SELECT (SELECT count(*) FROM installations) + (SELECT count(*) FROM events) AS n').get()).toEqual({ n: 0 })
  })
})

describe('statistics', () => {
  test('add up', async () => {
    new Catalogue(db).seed(SHIPPED)
    const [first, second] = [phone(), phone()]
    now = START - 40 * DAY
    await first.report([generation({ tokens: 10 })])
    now = START - 2 * DAY
    await first.report([
      generation({ quality: 'ULTRA', durationMillis: 3000 }),
      generation({ quality: 'ULTRA', durationMillis: 5000 }),
      generation({ quality: 'ULTRA', outcome: 'FAILED', tokens: 0 }),
    ])
    now = START
    await second.report([
      generation({ templateId: 'cute-cat', quality: null, tokens: 20 }),
      generation({ templateId: 'gone', quality: null, tokens: 20 }),
      { id: randomUUID(), at: now, type: 'canvas', strokes: 100 },
    ])
    const { get } = await signIn()
    const overview = await get('/api/overview?days=30')
    expect(overview.current).toEqual({ activeUsers: 2, drawings: 4, failures: 1, canvasRuns: 1, tokens: 120, newUsers: 1 })
    expect(overview.previous).toMatchObject({ activeUsers: 1, drawings: 1, tokens: 10, newUsers: 1 })
    expect(overview.totalUsers).toBe(2)
    expect((await get('/api/drawings')).total).toBe(6)
    expect((await get('/api/drawings?days=30')).total).toBe(5)
    expect((await get('/api/drawings?days=1')).total).toBe(2)
    expect(overview.daily).toHaveLength(30)
    expect(overview.daily.at(-3)).toEqual({ date: '2026-06-13', activeUsers: 1, photos: 2, templates: 0, tokens: 80, newUsers: 0 })
    expect(overview.daily.reduce((sum: number, day: { tokens: number }) => sum + day.tokens, 0)).toBe(overview.current.tokens)
    expect(overview.qualities).toEqual([{ name: 'ULTRA', count: 2 }])
    expect(overview.templates.map((t: { name: string }) => t.name)).toEqual(['Cute Cat', 'gone'])

    const ofSecond = await get(`/api/users/${second.id}?days=60`)
    expect(ofSecond.daily.filter((day: { newUsers: number }) => day.newUsers > 0)).toEqual([
      { date: '2026-06-15', activeUsers: 1, photos: 0, templates: 2, tokens: 40, newUsers: 1 },
    ])
    expect(await get('/api/qualities?days=30')).toEqual([
      { name: 'ULTRA', attempts: 3, count: 2, failures: 1, averageMillis: 4000, averageStrokes: 500, tokens: 80 },
    ])
    const { templates } = await get('/api/templates')
    expect(templates.find((t: { id: string }) => t.id === 'cute-cat')).toMatchObject({ drawings: 1, recentDrawings: 1, users: 1 })
  })

  test('days follow the time zone of the viewer', async () => {
    now = Date.UTC(2026, 5, 14, 22)
    await phone().report([generation()])
    now = START
    const { get } = await signIn()
    const dayOf = async (offset: number) =>
      (await get(`/api/overview?days=7&offset=${offset}`)).daily.find((day: { photos: number }) => day.photos === 1).date
    expect(await dayOf(0)).toBe('2026-06-14')
    expect(await dayOf(210)).toBe('2026-06-15')
  })

  test('users and drawings can be searched, filtered and paged', async () => {
    const devices = Array.from({ length: 30 }, phone)
    for (const [index, device] of devices.entries()) {
      now = START + index * 1000
      await device.report([generation({ tokens: index })], { language: index % 2 ? 'fa' : 'en' })
    }
    const { get } = await signIn()
    const firstPage = await get('/api/users?sort=tokens')
    expect(firstPage.total).toBe(30)
    expect(firstPage.items).toHaveLength(25)
    expect(firstPage.items[0].id).toBe(devices[29]!.id)
    expect((await get('/api/users?page=1')).items).toHaveLength(5)
    expect((await get('/api/users?language=fa')).total).toBe(15)
    expect((await get('/api/users?activity=inactive')).total).toBe(0)
    expect((await get(`/api/users?search=${devices[3]!.id.slice(0, 13)}`)).items.map((u: { id: string }) => u.id)).toEqual([devices[3]!.id])
    expect((await get('/api/users?search=%25')).total).toBe(0)
    expect((await get(`/api/drawings?userId=${devices[3]!.id}`)).items).toHaveLength(1)
    expect((await get('/api/drawings?quality=ULTRA')).total).toBe(0)
    expect((await get('/api/drawings?source=photo')).total).toBe(30)
    expect((await get('/api/drawings?source=template')).total).toBe(0)
  })

  test('a user can be deleted by an admin', async () => {
    const device = phone()
    await device.report([generation()])
    const { call } = await signIn()
    expect((await call('DELETE', `/api/users/${device.id}`)).statusCode).toBe(204)
    expect((await call('GET', `/api/users/${device.id}`)).statusCode).toBe(404)
  })
})

describe('the catalogue', () => {
  const content = { name: 'New Moon!', category: 'NATURE', complexity: 'SIMPLE', isPremium: false, aspectRatio: 1, strokes: '0 1 0,0 2000,2000', isPublished: true }

  test('publishes exactly what ships with the app until someone changes it', async () => {
    new Catalogue(db).seed(SHIPPED)
    const response = await app.inject('/v1/templates')
    const significant = SHIPPED.split('\n').filter((line) => line.trim() && !line.startsWith('#')).join('\n') + '\n'
    expect(response.body).toBe(significant)
    const again = await app.inject({ url: '/v1/templates', headers: { 'if-none-match': String(response.headers.etag) } })
    expect(again.statusCode).toBe(304)
    const tag = String(response.headers.etag)
    for (const changed of [`W/${tag}`, tag.replace(/"$/, '-gzip"')]) {
      expect((await app.inject({ url: '/v1/templates', headers: { 'if-none-match': changed } })).statusCode, changed).toBe(304)
    }
  })

  test('can be edited', async () => {
    new Catalogue(db).seed(SHIPPED)
    const { call } = await signIn()
    const before = (await app.inject('/v1/templates')).headers.etag
    const { id } = (await call('POST', '/api/templates', content)).json()
    expect(id).toBe('new-moon')
    const published = async () => parseCatalogue((await app.inject('/v1/templates')).body)
    expect((await published())[0]).toEqual({ id, ...content })
    expect((await app.inject('/v1/templates')).headers.etag).not.toBe(before)

    await call('PUT', `/api/templates/${id}`, { ...content, isPublished: false })
    expect((await published()).some((t) => t.id === id)).toBe(false)
    await call('POST', '/api/templates/cute-cat/top')
    expect((await published())[0]!.id).toBe('cute-cat')
    expect((await call('DELETE', '/api/templates/cute-cat')).statusCode).toBe(204)
    expect((await call('DELETE', '/api/templates/cute-cat')).statusCode).toBe(404)
    // Neither a restart nor a new template brings the deleted id back.
    expect(new Catalogue(db).seed(SHIPPED)).toBe(0)
    expect((await call('POST', '/api/templates', { ...content, name: 'Cute Cat' })).json().id).toBe('cute-cat-2')
  })

  test('refuses templates the app could not read', async () => {
    const { call } = await signIn()
    for (const bad of [
      { name: 'a|b' }, { name: 'a\nb' }, { name: '  ' }, { category: 'CARS' }, { aspectRatio: 0 },
      { strokes: '0 1 0,0' }, { strokes: '9 1 0,0 1,1' }, { strokes: '0 4 0,0 1,1' }, { strokes: '0 1 0,0 2001,1' }, { strokes: '0 1 0,0 -1,1' }, { strokes: 'T|x' },
    ]) {
      const response = await call('POST', '/api/templates', { ...content, ...bad })
      expect(response.statusCode, JSON.stringify(bad)).toBe(400)
    }
  })
})

test('the dashboard is served with its own routes and strict headers', async () => {
  const folder = mkdtempSync(join(tmpdir(), 'dashboard-'))
  mkdirSync(join(folder, 'assets'))
  writeFileSync(join(folder, 'index.html'), '<title>Dashboard</title>')
  writeFileSync(join(folder, 'assets', 'app-1.js'), '1')
  const site = await buildApp({ db, publicOrigin: ORIGIN, dashboard: folder })
  const page = await site.inject('/users/123')
  expect(page.body).toContain('Dashboard')
  expect(page.headers['content-security-policy']).toContain("default-src 'self'")
  expect(page.headers['cache-control']).toBe('no-cache')
  expect((await site.inject('/assets/app-1.js')).headers['cache-control']).toContain('immutable')
  expect((await site.inject('/assets/gone.js')).statusCode).toBe(404)
  expect((await site.inject('/api/nothing')).statusCode).toBe(404)
  await site.close()
  rmSync(folder, { recursive: true })
})

test('production needs an https address', () => {
  expect(() => readConfig({ NODE_ENV: 'production' })).toThrow('PUBLIC_URL')
  expect(() => readConfig({ NODE_ENV: 'production', PUBLIC_URL: 'http://a.test' })).toThrow('https')
  expect(readConfig({ NODE_ENV: 'production', PUBLIC_URL: 'https://a.test/' }).publicOrigin).toBe('https://a.test')
})
