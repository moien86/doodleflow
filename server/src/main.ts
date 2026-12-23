import { existsSync, readFileSync } from 'node:fs'
import { buildApp } from './app.js'
import { Catalogue } from './catalogue.js'
import { readConfig } from './config.js'
import { openDatabase } from './database.js'

const config = readConfig()
const db = openDatabase(config.database)
const app = await buildApp({
  db,
  publicOrigin: config.publicOrigin,
  dashboard: config.dashboard,
  trustedProxies: config.trustedProxies,
  store: config.store,
  logger: true,
})

if (existsSync(config.catalogue)) {
  const added = new Catalogue(db).seed(readFileSync(config.catalogue, 'utf8'))
  if (added > 0) app.log.info(`Added ${added} templates that ship with the app`)
} else {
  app.log.warn(`No catalogue at ${config.catalogue}`)
}
if (!existsSync(config.dashboard)) app.log.warn(`The dashboard is not built: ${config.dashboard} does not exist`)

for (const signal of ['SIGINT', 'SIGTERM'] as const) {
  process.once(signal, async () => {
    await app.close()
    db.close()
  })
}
await app.listen({ host: config.host, port: config.port })
