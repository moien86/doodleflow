import { execFileSync } from 'node:child_process'
import { mkdtempSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const cli = new URL('../../server/dist/cli.js', import.meta.url).pathname
process.env.DATABASE = join(mkdtempSync(join(tmpdir(), 'doodleflow-')), 'test.db')
process.env.PORT = '4399'
process.env.PUBLIC_URL = 'http://localhost:4399'
execFileSync('node', [cli, 'add', 'boss'], { input: 'correct horse battery\n' })
execFileSync('node', [cli, 'add', 'guest', 'viewer'], { input: 'correct horse battery\n' })
await import('../../server/dist/main.js')
