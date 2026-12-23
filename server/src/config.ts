import { fileURLToPath } from 'node:url'

export interface Config {
  /** Origin of the dashboard, e.g. https://admin.example.com. Requests that change something must come from it. */
  publicOrigin: string
  host: string
  port: number
  /** Addresses of reverse proxies, which may say who the visitor is. */
  trustedProxies: string
  database: string
  /** The built dashboard, served next to the API. */
  dashboard: string
  /** The catalogue that ships with the app; its templates are added to the database once. */
  catalogue: string
}

const inRepository = (path: string) => fileURLToPath(new URL(`../../${path}`, import.meta.url))

export function readConfig(env: NodeJS.ProcessEnv = process.env): Config {
  const publicUrl = env.PUBLIC_URL ?? (env.NODE_ENV === 'production' ? undefined : 'http://localhost:4310')
  if (!publicUrl) throw new Error('PUBLIC_URL is not set. See server/.env.example.')
  const origin = new URL(publicUrl).origin
  if (env.NODE_ENV === 'production' && !origin.startsWith('https://')) throw new Error('PUBLIC_URL must start with https://')
  const port = Number(env.PORT ?? 4310)
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error(`PORT is not valid: ${env.PORT}`)
  return {
    publicOrigin: origin,
    host: env.HOST ?? '127.0.0.1',
    port,
    trustedProxies: env.TRUSTED_PROXIES ?? 'loopback',
    database: env.DATABASE ?? inRepository('server/data/doodleflow.db'),
    dashboard: env.DASHBOARD ?? inRepository('admin/dist'),
    catalogue: env.CATALOGUE ?? inRepository('core/data/src/main/assets/templates.txt'),
  }
}
