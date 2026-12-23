import { execFileSync } from 'node:child_process'
import { generateKeyPairSync, sign } from 'node:crypto'
import { mkdtempSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const cli = new URL('../../server/dist/cli.js', import.meta.url).pathname
process.env.DATABASE = join(mkdtempSync(join(tmpdir(), 'doodleflow-')), 'test.db')
process.env.PORT = '4399'
process.env.PUBLIC_URL = 'http://localhost:4399'
// A key pair made up for these tests; the tests sign purchases with the private half.
const keys = generateKeyPairSync('rsa', { modulusLength: 2048 })
process.env.MYKET_PUBLIC_KEY = keys.publicKey.export({ format: 'der', type: 'spki' }).toString('base64')
process.env.PRICE_MONTHLY = '99000'
execFileSync('node', [cli, 'add', 'boss'], { input: 'correct horse battery\n' })
execFileSync('node', [cli, 'add', 'guest', 'viewer'], { input: 'correct horse battery\n' })
await import('../../server/dist/main.js')

const receipt = JSON.stringify({
  packageName: 'com.doodleflow', productId: 'premium_monthly', purchaseTime: Date.now() - 1000, purchaseState: 0, purchaseToken: 'e2e-purchase',
})
const signature = sign('RSA-SHA1', Buffer.from(receipt), keys.privateKey).toString('base64')
await fetch('http://127.0.0.1:4399/v1/purchases', {
  method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ receipt, signature }),
})
