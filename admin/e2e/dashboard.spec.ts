import { randomUUID } from 'node:crypto'
import { expect, type Page, test } from '@playwright/test'

const DAY = 86_400_000
const phones = Array.from({ length: 28 }, () => ({ id: randomUUID(), secret: randomUUID() }))
const pick = <T,>(values: T[], n: number) => values[n % values.length]!
const SCREENSHOTS = process.env.SCREENSHOTS

/** Reports like those of the app, through the same door. The numbers follow a fixed pattern, so tests can rely on them. */
test.beforeAll(async ({ request }) => {
  for (const [n, phone] of phones.entries()) {
    const events = Array.from({ length: 1 + (n * 7) % 12 }, (_, i) => {
      const at = Date.now() - ((n * 3 + i * 5) % 28) * DAY - 60_000
      const isTemplate = (n + i) % 3 === 0
      return [
        { id: randomUUID(), at, type: 'open' },
        {
          id: randomUUID(), at, type: 'generation', templateId: isTemplate ? pick(['cute-cat', 'heart-balloons', 'cats-in-love'], n) : null,
          style: pick(['SKETCH', 'LINE_ART', 'PENCIL', 'ARTISTIC'], n + i), complexity: pick(['SIMPLE', 'MEDIUM', 'DETAILED'], i),
          quality: isTemplate ? null : pick(['MAX', 'ULTRA', 'ULTRA_MAX', 'ULTRA'], n + i), outcome: (n + i) % 11 === 10 ? 'FAILED' : 'COMPLETED',
          tokens: 40, strokes: 900, durationMillis: 1500 + 700 * i,
        },
      ]
    }).flat()
    const response = await request.post('/v1/usage', {
      headers: { Authorization: `Bearer ${phone.id}.${phone.secret}` },
      data: { appVersion: n % 4 ? '0.3.0' : '0.3.1', androidVersion: '14', language: pick(['fa', 'en', 'de'], n), tokenBalance: n % 5 ? 60 : null, events },
    })
    expect(response.status()).toBe(204)
  }
})

async function signIn(page: Page, username = 'boss') {
  await page.goto('/')
  await page.getByLabel('User name').fill(username)
  await page.getByLabel('Password').fill('correct horse battery')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: 'Overview' })).toBeVisible()
}

test.beforeEach(({ page }) => {
  page.on('pageerror', (error) => { throw error })
  page.on('console', (message) => {
    if (message.type() === 'error' && !/status of 4\d\d/.test(message.text())) throw new Error(message.text())
  })
})

test('signing in and out', async ({ page }) => {
  await page.goto('/users')
  await page.getByLabel('User name').fill('boss')
  await page.getByLabel('Password').fill('nope')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('alert')).toHaveText('Wrong user name or password.')
  await page.getByLabel('Password').fill('correct horse battery')
  await page.getByRole('button', { name: 'Sign in' }).click()
  // Back to the page that was asked for, also after a reload.
  await expect(page.getByRole('heading', { name: 'Users' })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('heading', { name: 'Users' })).toBeVisible()
  await page.getByRole('button', { name: 'Sign out' }).click()
  await expect(page.getByLabel('Password')).toBeVisible()
})

test('the overview agrees with what the phones reported', async ({ page }) => {
  await signIn(page)
  await expect(page.locator('.tile', { hasText: 'Active users' }).locator('.value')).toHaveText('28')
  await expect(page.locator('.recharts-bar-rectangle').first()).toBeVisible()
  await page.locator('.card', { hasText: 'Drawings per day' }).getByRole('button', { name: 'Table' }).click()
  const cells = await page.locator('.card', { hasText: 'Drawings per day' }).locator('td.number').allTextContents()
  const drawings = cells.reduce((sum, cell) => sum + Number(cell), 0)
  await expect(page.locator('.tile').filter({ has: page.getByRole('heading', { name: 'Drawings', exact: true }) }).locator('.value')).toHaveText(String(drawings))
  await page.getByLabel('Period').selectOption('Last 7 days')
  await expect(page).toHaveURL(/days=7/)

  // Purchases of Premium. In this test because every sign-in counts towards the limit.
  await page.getByRole('link', { name: 'Premium' }).click()
  await expect(page.locator('.tile', { hasText: 'Active now' }).locator('.value')).toHaveText('1')
  await expect(page.locator('.tile', { hasText: 'Income in Toman' }).locator('.value')).toHaveText('99K')
  const row = page.locator('tbody tr')
  await expect(row).toHaveCount(1)
  await expect(row).toContainText('30 days')
  await expect(row).toContainText('Active')
  if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/premium.png` })
})

test('users can be found, inspected and deleted', async ({ page }) => {
  await signIn(page)
  await page.getByRole('link', { name: 'Users' }).click()
  await expect(page.getByText('1–25 of 28')).toBeVisible()
  await page.getByRole('button', { name: 'Next' }).click()
  await expect(page.getByText('26–28 of 28')).toBeVisible()
  await page.getByLabel('Search by ID').fill(phones[1]!.id.slice(0, 8))
  await expect(page.getByText('1–1 of 1')).toBeVisible()
  await page.getByRole('link', { name: phones[1]!.id.slice(0, 8) }).click()
  await expect(page.getByText(phones[1]!.id)).toBeVisible()
  await expect(page.getByText('1–8 of 8')).toBeVisible()
  await page.getByRole('button', { name: 'Delete statistics' }).click()
  await page.getByRole('button', { name: 'Delete', exact: true }).click()
  await expect(page.getByText('1–25 of 27')).toBeVisible()
})

test('drawings can be filtered', async ({ page }) => {
  await signIn(page)
  await page.getByRole('link', { name: 'Drawings', exact: true }).click()
  await page.getByLabel('Quality').selectOption('Ultra Max')
  await expect(page.locator('.card').last().locator('tbody tr').first()).toContainText('Ultra Max')
  await page.getByLabel('Result').selectOption('Failed')
  await expect(page.locator('.card').last().locator('tbody tr').first()).toContainText('Failed')
})

test('a template goes from an SVG file to the app and back', async ({ page, request }) => {
  await signIn(page)
  await page.getByRole('link', { name: 'Templates' }).click()
  await expect(page.getByRole('heading', { name: 'All 66 templates' })).toBeVisible()
  await page.getByRole('button', { name: 'Add template' }).click()
  const upload = (svg: string) => page.locator('input[type=file]').setInputFiles({ name: 'two rings.svg', mimeType: 'image/svg+xml', buffer: Buffer.from(svg) })
  await upload('<html/>')
  await expect(page.getByRole('alert')).toContainText('not a valid SVG')
  await upload(`<svg xmlns="http://www.w3.org/2000/svg" onload="window.hacked=1"><script>window.hacked=1</script>
    <g transform="translate(20 0) scale(2)" fill="none" stroke="#e01060" stroke-width="1">
      <circle cx="50" cy="50" r="40"/><path d="M10 10L20 10M90 90L100 90"/></g>
    <rect x="30" y="30" width="10" height="10" style="fill:#000"/></svg>`)
  await expect(page.getByText('4 strokes')).toBeVisible()
  await expect(page.getByLabel('Name', { exact: true })).toHaveValue('two rings')
  await page.getByRole('button', { name: 'Add', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'All 67 templates' })).toBeVisible()
  expect(await page.evaluate(() => 'hacked' in window)).toBe(false)

  const catalogue = async () => (await request.get('/v1/templates')).text()
  const published = await catalogue()
  expect(published).toMatch(/^T\|two-rings\|two rings\|LOVE\|MEDIUM\|0\|\d/)
  const strokes = published.split('\n').slice(1, 5)
  expect(strokes.map((line) => line[0])).toEqual(['1', '0', '1', '1'])
  expect(strokes[0]!.split(' ').length).toBeGreaterThan(20)

  await page.getByRole('button', { name: 'Edit two rings' }).click()
  await page.getByLabel('Published in the app').uncheck()
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.locator('.gallery li', { hasText: 'two rings' }).getByText('Hidden')).toBeVisible()
  expect(await catalogue()).not.toContain('two-rings')

  await page.getByRole('button', { name: 'Edit two rings' }).click()
  await page.getByRole('button', { name: 'Delete template' }).click()
  await page.getByRole('button', { name: 'Delete', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'All 66 templates' })).toBeVisible()
})

test('a viewer sees no way to change anything', async ({ page }) => {
  await signIn(page, 'guest')
  await page.getByRole('link', { name: 'Templates' }).click()
  await page.getByRole('button', { name: 'Show Cute Cat' }).click()
  await expect(page.getByLabel('Name', { exact: true })).toBeDisabled()
  await expect(page.getByRole('button', { name: 'Save' })).toHaveCount(0)
  await page.getByRole('button', { name: 'Close' }).last().click()
  await expect(page.getByRole('button', { name: 'Add template' })).toHaveCount(0)
})

for (const [name, options] of Object.entries({
  light: { colorScheme: 'light', viewport: { width: 1360, height: 900 } },
  dark: { colorScheme: 'dark', viewport: { width: 1360, height: 900 } },
  phone: { colorScheme: 'light', viewport: { width: 390, height: 844 } },
} as const)) {
  test.describe(name, () => {
    test.use(options)
    test('no page is wider than the screen', async ({ page }) => {
      await signIn(page)
      for (const path of ['/', '/users', `/users/${phones[3]!.id}`, '/drawings', '/templates', '/premium', '/account']) {
        await page.goto(path)
        await page.waitForLoadState('networkidle')
        const [content, screen] = await page.evaluate(() => [document.documentElement.scrollWidth, innerWidth])
        expect(content, path).toBeLessThanOrEqual(screen!)
        if (SCREENSHOTS) await page.screenshot({ path: `${SCREENSHOTS}/${name}${path.replace(/\/.*\//, '-').replace('/', '-')}.png`.slice(0, 200), fullPage: path !== '/templates' })
      }
    })
  })
}
