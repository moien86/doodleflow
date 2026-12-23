import { existsSync } from 'node:fs'
import cookie from '@fastify/cookie'
import rateLimit from '@fastify/rate-limit'
import fastifyStatic from '@fastify/static'
import Fastify, { type FastifyInstance, type FastifyReply, type FastifyRequest, type FastifyServerOptions } from 'fastify'
import { type Admin, Admins, SESSION_MILLIS } from './admins.js'
import { Catalogue, InvalidTemplate, type Template, templateSchema } from './catalogue.js'
import type { Database } from './database.js'
import { CATEGORIES, OUTCOMES, QUALITIES, STYLES } from './domain.js'
import { Premium, purchaseSchema, type StoreSettings } from './premium.js'
import { type DrawingFilter, type Range, Statistics, type UserFilter } from './statistics.js'
import { type Report, reportSchema, Usage } from './usage.js'

export interface Options {
  db: Database
  publicOrigin: string
  /** Folder with the built dashboard. */
  dashboard?: string
  /** Without it, purchases are not checked. */
  store?: StoreSettings
  /** For requests to Myket. */
  request?: typeof fetch
  now?: () => number
  logger?: boolean
  trustedProxies?: string
}

declare module 'fastify' {
  interface FastifyRequest {
    admin?: Admin
  }
}

const SESSION_COOKIE = '__Host-doodleflow'
const COOKIE_OPTIONS = { path: '/', httpOnly: true, secure: true, sameSite: 'strict' } as const

const range = {
  days: { type: 'integer', minimum: 1, maximum: 366, default: 30 },
  offset: { type: 'integer', minimum: -840, maximum: 840, default: 0 },
}
const page = { type: 'integer', minimum: 0, maximum: 100_000, default: 0 }
const text = { type: 'string', maxLength: 64 }
const query = (properties: object) => ({ querystring: { type: 'object', properties } })

export async function buildApp({ db, publicOrigin, dashboard, store, request, now = Date.now, logger = false, trustedProxies = 'loopback' }: Options): Promise<FastifyInstance> {
  // Addresses of visitors are used for rate limits in memory, but never written down.
  const logs: FastifyServerOptions['logger'] = {
    serializers: { req: (request) => ({ method: request.method, url: request.url?.split('?')[0] }) },
  }
  const app: FastifyInstance = Fastify({
    logger: logger && logs,
    trustProxy: trustedProxies,
    bodyLimit: 1024 * 1024,
  })
  const admins = new Admins(db, now)
  const usage = new Usage(db, now)
  const catalogue = new Catalogue(db, now)
  const premium = new Premium(db, store, now, request)
  const statistics = new Statistics(db, now)

  await app.register(cookie)
  await app.register(rateLimit, { global: false })

  app.addHook('onSend', async (request, reply) => {
    reply.headers({
      'Content-Security-Policy': "default-src 'self'; img-src 'self' data:; object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'",
      'X-Content-Type-Options': 'nosniff',
      'Referrer-Policy': 'no-referrer',
      'Cross-Origin-Opener-Policy': 'same-origin',
    })
    if (publicOrigin.startsWith('https://')) reply.header('Strict-Transport-Security', 'max-age=31536000')
    if (request.url.startsWith('/api/')) reply.header('Cache-Control', 'no-store')
  })

  app.setErrorHandler((error: Error & { statusCode?: number }, request, reply) => {
    if (error instanceof InvalidTemplate) return reply.code(400).send({ message: error.message })
    const status = error.statusCode ?? 500
    if (status < 500) return reply.code(status).send({ message: error.message })
    request.log.error(error)
    return reply.code(500).send({ message: 'Something went wrong on the server.' })
  })

  // ---- For the app -------------------------------------------------------------------------------------------------

  app.register(async (v1) => {
    // Generous, because many phones can share one address in a mobile network.
    await v1.register(rateLimit, { max: 300, timeWindow: '1 minute' })

    v1.get('/v1/health', async () => {
      db.prepare('SELECT 1').get()
      return { status: 'ok' }
    })

    v1.get('/v1/templates', async (request, reply) => {
      const { text, etag } = catalogue.publish()
      reply.header('ETag', etag).header('Cache-Control', 'no-cache')
      // Proxies that compress the answer change the tag: Nginx makes it a weak one, Apache adds a suffix.
      if (request.headers['if-none-match']?.replace(/^W\//, '').replace(/-gzip"$/, '"') === etag) return reply.code(304).send()
      return reply.type('text/plain; charset=utf-8').send(text)
    })

    v1.post<{ Body: Report }>('/v1/usage', { schema: { body: reportSchema } }, async (request, reply) => {
      const installation = installationOf(request)
      if (!installation || !usage.accept(installation.id, installation.secret, request.body)) return reply.code(401).send()
      return reply.code(204).send()
    })

    // 204: the plan runs. 402: it does not, or this is no purchase. Anything else tells the app to trust the store.
    v1.post<{ Body: { receipt: string; signature: string } }>('/v1/purchases', { schema: { body: purchaseSchema } }, async (request, reply) => {
      if (!premium.isConfigured) return reply.code(503).send()
      return reply.code((await premium.check(request.body.receipt, request.body.signature)) ? 204 : 402).send()
    })

    v1.delete('/v1/usage', async (request, reply) => {
      const installation = installationOf(request)
      if (!installation || !usage.forget(installation.id, installation.secret)) return reply.code(401).send()
      return reply.code(204).send()
    })
  })

  // ---- For the dashboard -------------------------------------------------------------------------------------------

  app.register(async (api) => {
    /** Another website must not be able to use the session of a signed-in admin. */
    api.addHook('onRequest', async (request, reply) => {
      if (request.method !== 'GET' && request.headers.origin !== publicOrigin) {
        return reply.code(403).send({ message: 'This request did not come from the dashboard. Check PUBLIC_URL on the server.' })
      }
    })

    api.post<{ Body: { username: string; password: string } }>(
      '/api/login',
      {
        config: { rateLimit: { max: 10, timeWindow: '15 minutes' } },
        schema: {
          body: {
            type: 'object',
            required: ['username', 'password'],
            properties: { username: { type: 'string', maxLength: 64 }, password: { type: 'string', maxLength: 200 } },
          },
        },
      },
      async (request, reply) => {
        const admin = await admins.verify(request.body.username, request.body.password)
        if (!admin) return reply.code(401).send({ message: 'Wrong user name or password.' })
        reply.setCookie(SESSION_COOKIE, admins.startSession(admin), { ...COOKIE_OPTIONS, maxAge: SESSION_MILLIS / 1000 })
        return { username: admin.username, role: admin.role }
      },
    )

    api.post('/api/logout', async (request, reply) => {
      const token = request.cookies[SESSION_COOKIE]
      if (token) admins.endSession(token)
      return reply.clearCookie(SESSION_COOKIE, COOKIE_OPTIONS).code(204).send()
    })

    // Every route registered from here on needs a session, and everything but reading needs the admin role.
    api.register(async (guarded) => {
      guarded.addHook('onRequest', async (request, reply) => {
        const token = request.cookies[SESSION_COOKIE]
        request.admin = token ? admins.forSession(token) : undefined
        if (!request.admin) return reply.code(401).send({ message: 'Please sign in.' })
        const isOwnAccount = request.routeOptions.url === '/api/password'
        if (request.method !== 'GET' && !isOwnAccount && request.admin.role !== 'admin') {
          return reply.code(403).send({ message: 'Your account can look at everything but not change anything.' })
        }
      })

      guarded.get('/api/me', async (request) => ({ username: request.admin!.username, role: request.admin!.role }))

      guarded.post<{ Body: { current: string; next: string } }>(
        '/api/password',
        {
          config: { rateLimit: { max: 10, timeWindow: '15 minutes' } },
          schema: {
            body: {
              type: 'object',
              required: ['current', 'next'],
              properties: { current: { type: 'string', maxLength: 200 }, next: { type: 'string', minLength: 12, maxLength: 200 } },
            },
          },
        },
        async (request, reply) => {
          const admin = await admins.verify(request.admin!.username, request.body.current)
          if (!admin) return reply.code(400).send({ message: 'The current password is wrong.' })
          await admins.setPassword(admin.username, request.body.next)
          // Setting a password ends all sessions; the person who did it stays signed in with a new one.
          reply.setCookie(SESSION_COOKIE, admins.startSession(admin), { ...COOKIE_OPTIONS, maxAge: SESSION_MILLIS / 1000 })
          return reply.code(204).send()
        },
      )

      guarded.get<{ Querystring: Range }>('/api/overview', { schema: query(range) }, async (request) => statistics.overview(request.query))

      guarded.get<{ Querystring: UserFilter }>(
        '/api/users',
        {
          schema: query({
            search: text,
            activity: { enum: ['active', 'inactive'] },
            language: text,
            appVersion: text,
            sort: { enum: ['lastSeen', 'firstSeen', 'drawings', 'tokens'], default: 'lastSeen' },
            page,
          }),
        },
        async (request) => statistics.users(request.query),
      )
      guarded.get<{ Params: { id: string }; Querystring: Range }>('/api/users/:id', { schema: query(range) }, async (request, reply) => {
        return statistics.user(request.params.id, request.query) ?? notFound(reply)
      })
      guarded.delete<{ Params: { id: string } }>('/api/users/:id', async (request, reply) => {
        return usage.delete(request.params.id) ? reply.code(204).send() : notFound(reply)
      })

      guarded.get<{ Querystring: DrawingFilter }>(
        '/api/drawings',
        {
          schema: query({
            source: { enum: ['photo', 'template'] },
            quality: { enum: [...QUALITIES] },
            style: { enum: [...STYLES] },
            outcome: { enum: [...OUTCOMES] },
            templateId: text,
            userId: text,
            days: { type: 'integer', minimum: 1, maximum: 366 },
            offset: range.offset,
            page,
          }),
        },
        async (request) => statistics.drawings(request.query),
      )
      guarded.get<{ Querystring: Range }>('/api/qualities', { schema: query(range) }, async (request) => statistics.qualities(request.query))

      guarded.get<{ Querystring: Range & { page: number } }>('/api/premium', { schema: query({ ...range, page }) }, async (request) =>
        premium.overview(request.query),
      )

      guarded.get<{ Querystring: Range }>('/api/templates', { schema: query(range) }, async (request) => {
        const use = statistics.templateUse(request.query)
        const templates = catalogue.list().map((t) => ({ ...t, ...(use.get(t.id) ?? { drawings: 0, recentDrawings: 0, users: 0 }) }))
        return { templates, categories: CATEGORIES }
      })
      guarded.post<{ Body: Omit<Template, 'id'> }>('/api/templates', { schema: { body: templateSchema } }, async (request, reply) => {
        return reply.code(201).send({ id: catalogue.create(request.body) })
      })
      guarded.put<{ Params: { id: string }; Body: Omit<Template, 'id'> }>(
        '/api/templates/:id',
        { schema: { body: templateSchema } },
        async (request, reply) => (catalogue.update(request.params.id, request.body) ? reply.code(204).send() : notFound(reply)),
      )
      guarded.post<{ Params: { id: string } }>('/api/templates/:id/top', async (request, reply) =>
        catalogue.moveToTop(request.params.id) ? reply.code(204).send() : notFound(reply),
      )
      guarded.delete<{ Params: { id: string } }>('/api/templates/:id', async (request, reply) =>
        catalogue.delete(request.params.id) ? reply.code(204).send() : notFound(reply),
      )
    })
  })

  if (dashboard && existsSync(dashboard)) {
    await app.register(fastifyStatic, {
      root: dashboard,
      // Built files have a hash in their name; index.html decides which ones are current.
      setHeaders: (reply, path) => {
        reply.header('Cache-Control', path.includes('/assets/') ? 'public, max-age=31536000, immutable' : 'no-cache')
      },
    })
  }
  app.setNotFoundHandler((request, reply) => {
    const isPage = request.method === 'GET' && !/^\/(api|v1|assets)\//.test(request.url)
    // The dashboard has its own router, so any other address is one of its pages.
    if (isPage && dashboard && existsSync(dashboard)) return reply.sendFile('index.html')
    return notFound(reply)
  })
  return app
}

const notFound = (reply: FastifyReply) => reply.code(404).send({ message: 'Not found.' })

function installationOf(request: FastifyRequest): { id: string; secret: string } | undefined {
  const uuid = '[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
  const [, id, secret] = new RegExp(`^Bearer (${uuid})\\.(${uuid})$`).exec(request.headers.authorization ?? '') ?? []
  return id && secret ? { id, secret } : undefined
}
